package com.studentunion.identity.persistence;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.application.IdentityAudit;
import com.studentunion.identity.application.session.ClientContext;
import com.studentunion.identity.application.session.SessionService;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.batch.testsupport.AdminBatchHttp;
import com.studentunion.shared.domain.ActorRole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = "spring.datasource.hikari.transaction-isolation=TRANSACTION_REPEATABLE_READ")
@Sql(statements = "TRUNCATE user_account, city, admin_audit_log CASCADE")
@DisplayName("批量会员治理与管理员防锁死")
class IdentityBatchPersistenceTests extends AdminBatchHttp {
    private static final UUID SELF = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String SUSPEND = "users/batch-suspend";
    @Autowired
    TransactionTemplate transactions;
    @Autowired
    SessionService sessions;

    @Test
    @DisplayName("同批停用自身返回单项冲突，其他会员正常停用并吊销会话")
    void rejectsSelfAndSuspendsOther() throws Exception {
        UUID member = account(UUID.randomUUID(), ActorRole.MEMBER);
        account(SELF, ActorRole.ADMIN);
        String session = sessions.issue(member, new ClientContext("127.0.0.1", null));

        batch(SUSPEND, reason(), List.of(target(SELF), target(member))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].version").value(1));

        assertThat(sessions.resolve(session)).isEmpty();
        assertThat(jdbc.sql("SELECT id FROM user_account WHERE status='ACTIVE'").query(UUID.class).list())
                .containsExactly(SELF);
        assertThat(jdbc.sql("SELECT target_id FROM admin_audit_log WHERE action=:action")
                .param("action", IdentityAudit.USER_SUSPENDED.code())
                .query(String.class).list()).containsExactly(member.toString());
    }

    @Test
    @DisplayName("两批互停同时等待治理锁，即便连接默认可重复读，获锁后仍保留一名活跃管理员")
    void preservesLastAdminAcrossBatches() throws Exception {
        UUID first = account(UUID.randomUUID(), ActorRole.ADMIN);
        UUID second = account(UUID.randomUUID(), ActorRole.ADMIN);
        var start = new CountDownLatch(1);
        try (ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<JsonNode> a = workers.submit(() -> suspendAfter(start, first, second));
            Future<JsonNode> b = workers.submit(() -> suspendAfter(start, second, first));
            // 让两笔治理事务都在同一锁前排队，再放行，重现取锁前已建立数据库快照的情况。
            transactions.executeWithoutResult(_ -> {
                jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended('identity:admin-governance',0))")
                        .query((rs, row) -> true).single();
                start.countDown();
                await().atMost(10, TimeUnit.SECONDS).until(() -> jdbc.sql("""
                        SELECT count(*) FROM pg_locks WHERE locktype='advisory' AND NOT granted
                        AND database=(SELECT oid FROM pg_database WHERE datname=current_database())
                        """).query(Integer.class).single() == 2);
            });

            List<JsonNode> items = List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
            assertThat(items).extracting(item -> item.required("status").asString())
                    .containsExactlyInAnyOrder("SUCCEEDED", "FAILED");
            assertThat(items).filteredOn(item -> item.required("status").asString().equals("FAILED")).singleElement()
                    .satisfies(item -> assertThat(item.required("errorCode").asString()).isEqualTo("CONFLICT"));
        }
        assertThat(jdbc.sql(
                "SELECT count(*) FROM user_account a JOIN user_role r ON a.id=r.user_id WHERE a.status='ACTIVE' AND r.role='ADMIN'")
                .query(Integer.class).single()).isOne();
    }

    @Test
    @DisplayName("批量恢复仅更新已停用且版本匹配的账号")
    void activatesCurrentSuspension() throws Exception {
        UUID active = account(UUID.randomUUID(), ActorRole.MEMBER);
        UUID suspended = account(UUID.randomUUID(), ActorRole.MEMBER);
        jdbc.sql("UPDATE user_account SET status='SUSPENDED' WHERE id=?").param(suspended).update();

        batch("users/batch-activate", reason(), List.of(target(active), target(suspended))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].version").value(1));
        assertThat(jdbc.sql("SELECT status FROM user_account WHERE id=?").param(suspended).query(String.class).single())
                .isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("批量登出保留自己的设备，只吊销其他会员的会话")
    void revokesOnlyOtherSessions() throws Exception {
        account(SELF, ActorRole.ADMIN);
        UUID member = account(UUID.randomUUID(), ActorRole.MEMBER);
        var client = new ClientContext("127.0.0.1", null);
        String own = sessions.issue(SELF, client);
        String other = sessions.issue(member, client);
        ObjectNode request = reason().set("userIds", json.valueToTree(List.of(SELF, member)));

        batch("users/batch-revoke-sessions", request).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].status").value("SUCCEEDED"));

        assertThat(sessions.resolve(own)).isPresent();
        assertThat(sessions.resolve(other)).isEmpty();
    }

    @Test
    @DisplayName("停用城市使整批保留原授权")
    void checksDirectoryBeforeReplacingGrants() throws Exception {
        UUID reviewer = reviewerWithGrant();
        jdbc.sql("INSERT INTO city(code,name,site_domain,enabled) VALUES ('off','停用','off.test',false)").update();
        ObjectNode request = reason().set("userIds", json.valueToTree(List.of(reviewer)));
        request.putArray("cityCodes").add("cd").add("off");

        write(put(ADMIN + "users/batch-review-cities"), request).andExpect(status().isBadRequest());
        assertThat(jdbc.sql("SELECT city_code FROM reviewer_city_grant WHERE user_id=?").param(reviewer)
                .query(String.class).list()).containsExactly("cd");
    }

    @Test
    @DisplayName("空城市集合清空审核员授权，缺少审核角色的目标单独失败")
    void clearsEligibleReviewers() throws Exception {
        UUID reviewer = reviewerWithGrant();
        UUID member = account(UUID.randomUUID(), ActorRole.MEMBER);
        ObjectNode request = reason().set("userIds", json.valueToTree(List.of(member, reviewer)));
        request.putArray("cityCodes");
        write(put(ADMIN + "users/batch-review-cities"), request).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].status").value("SUCCEEDED"));
        assertThat(jdbc.sql("SELECT count(*) FROM reviewer_city_grant").query(Integer.class).single()).isZero();
    }

    private JsonNode suspendAfter(CountDownLatch start, UUID actor, UUID target) throws Exception {
        ObjectNode request = reason().set("items", json.valueToTree(List.of(new VersionedTarget<>(target, 0L))));
        assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
        return body(write(post(ADMIN + SUSPEND).with(user(actor.toString()).roles(ActorRole.ADMIN.roleName())), request)
                .andExpect(status().isOk())).required("items").required(0);
    }

    private UUID reviewerWithGrant() {
        UUID reviewer = account(UUID.randomUUID(), ActorRole.REVIEWER);
        jdbc.sql("INSERT INTO city(code,name,site_domain,enabled) VALUES ('cd','成都','cd.test',true)").update();
        jdbc.sql("INSERT INTO reviewer_city_grant(user_id,city_code) VALUES (?,'cd')").param(reviewer).update();
        return reviewer;
    }

    private ObjectNode reason() { return json.createObjectNode().put("reason", "复核"); }

    private UUID account(UUID id, ActorRole role) {
        String name = id.toString().replace("-", "");
        jdbc.sql(
                "INSERT INTO user_account(id,username,display_name,invite_code,status) VALUES (?,?,'会员',upper(?),'ACTIVE')")
                .params(id, name, name).update();
        jdbc.sql("INSERT INTO user_role(user_id,role) VALUES (?,?)").params(id, role.roleName()).update();
        return id;
    }
}
