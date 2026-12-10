package com.studentunion.incentive.persistence;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.incentive.PointsStanding;
import com.studentunion.incentive.application.IncentiveAudit;
import com.studentunion.incentive.domain.adjustment.AdjustmentKind;
import com.studentunion.shared.domain.ActorRole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("逐会员人工调账的账本幂等与回滚")
class BatchAdjustmentPersistenceTests extends IncentiveBatchHttp {
    private static final String PATH = "incentives/accounts/batch-adjustments";
    @Autowired
    PointsAccountPort accounts;

    @ParameterizedTest
    @EnumSource(AdjustmentKind.class)
    @DisplayName("停用账号可参与订正，同批重排重试时两位会员各只有一笔分录和一条脱敏审计")
    void replaysPerMember(AdjustmentKind kind) throws Exception {
        UUID active = member(true);
        UUID suspended = member(false);
        ObjectNode request = command(List.of(active, suspended)).put("kind", kind.name()).put("reason", "含 token 的记录");

        batch(PATH, request).andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(2));
        request.set("userIds", json.valueToTree(List.of(suspended, active)));
        batch(PATH, request).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(suspended.toString()))
                .andExpect(jsonPath("$.succeededCount").value(2));

        for (UUID id : List.of(active, suspended)) {
            assertThat(accounts.getStanding(id)).isEqualTo(new PointsStanding(id,
                    kind == AdjustmentKind.POINTS ? 9 : 0, 0, kind == AdjustmentKind.REPUTATION ? 9 : 0));
            assertThat(jdbc.sql("""
                    SELECT idempotency_key FROM points_ledger WHERE user_id=:id
                    UNION ALL SELECT idempotency_key FROM reputation_event WHERE user_id=:id
                    """).param("id", id).query(String.class).list()).containsExactly("manual-adj:batch:"
                    + request.required("batchIdempotencyKey").asString() + ":" + id.toString().replace("-", ""));
            assertThat(jdbc.sql("SELECT reason FROM admin_audit_log WHERE action=? AND target_id=?")
                    .params(IncentiveAudit.ADJUST.code(), id.toString()).query(String.class).list())
                    .containsExactly("运营核账（详情已隐去）");
        }
    }

    @Test
    @DisplayName("可用积分不足只回滚该会员的开户与扣减，后续会员正常入账")
    void isolatesInsufficientFunds() throws Exception {
        UUID empty = member(true);
        UUID funded = member(true);
        jdbc.sql("INSERT INTO incentive_account(user_id,available_points) VALUES (?,15)").param(funded).update();
        ObjectNode debit = command(List.of(empty, funded)).put("direction", "DEBIT");

        batch(PATH, debit).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].errorCode").value("BUSINESS_ERROR"))
                .andExpect(jsonPath("$.items[1].status").value("SUCCEEDED"));

        assertThat(jdbc.sql("SELECT count(*) FROM incentive_account WHERE user_id=?").param(empty).query(Integer.class)
                .single()).isZero();
        assertThat(jdbc.sql("SELECT available_delta FROM points_ledger WHERE user_id=?").param(funded).query(Long.class)
                .list())
                .containsExactly(-9L);
        assertThat(accounts.getStanding(funded).availablePoints()).isEqualTo(6);
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=?").param(empty.toString())
                .query(Integer.class).single())
                .isZero();
    }

    @Test
    @DisplayName("同键改金额仅在已记账的会员上冲突，首次出现的目标仍可成功")
    void rejectsChangedMeaningPerMember() throws Exception {
        UUID posted = member(true);
        UUID fresh = member(true);
        ObjectNode request = command(List.of(posted));
        batch(PATH, request).andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(1));

        request.put("amount", 10).set("userIds", json.valueToTree(List.of(posted, fresh)));
        batch(PATH, request).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].status").value("SUCCEEDED"));

        assertThat(accounts.getStanding(posted).availablePoints()).isEqualTo(9);
        assertThat(accounts.getStanding(fresh).availablePoints()).isEqualTo(10);
    }

    @Test
    @DisplayName("同一批次并发提交两次都收到成功回执，资金与审计仅写一次")
    void concurrentReplay() throws Exception {
        UUID id = member(true);
        ObjectNode request = command(List.of(id));
        var start = new CyclicBarrier(2);
        Callable<JsonNode> submit = () -> {
            start.await(10, TimeUnit.SECONDS);
            return body(write(post(ADMIN + PATH).with(user(id.toString()).roles(ActorRole.ADMIN.roleName())), request)
                    .andExpect(status().isOk()));
        };

        try (ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<JsonNode> first = workers.submit(submit);
            Future<JsonNode> second = workers.submit(submit);
            assertThat(first.get(10, TimeUnit.SECONDS).required("succeededCount").asInt()).isOne();
            assertThat(second.get(10, TimeUnit.SECONDS).required("succeededCount").asInt()).isOne();
        }

        assertThat(accounts.getStanding(id).availablePoints()).isEqualTo(9);
        assertThat(
                jdbc.sql("SELECT count(*) FROM points_ledger WHERE user_id=?").param(id).query(Integer.class).single())
                .isOne();
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=?").param(id.toString())
                .query(Integer.class).single()).isOne();
    }

    private ObjectNode command(List<UUID> users) {
        ObjectNode request = json.createObjectNode().put("kind", "POINTS").put("direction", "CREDIT").put("amount", 9)
                .put("batchIdempotencyKey", UUID.randomUUID().toString()).put("reason", "核账");
        return request.set("userIds", json.valueToTree(users));
    }
}
