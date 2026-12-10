package com.studentunion.incentive.persistence;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.incentive.application.IncentiveAudit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("发言、日结及任务进度的逐项事务")
class IncentiveSyncBatchPersistenceTests extends IncentiveBatchHttp {
    private static final String SPEECH = ADMIN + "incentives/speech-samples/batch";
    @Autowired
    Clock clock;

    @Test
    @DisplayName("乱序补录保留最新快照，无绑定及停用账号跳过，另一统计日的有效观测仍写入")
    void isolatesLateAndUnboundSamples() throws Exception {
        UUID eligible = bind(41, true);
        bind(42, false);
        ObjectNode initial = json.createObjectNode();
        initial.putArray("items").add(sample(41, "2019-01-01", 80, "12:30:00"));
        write(put(SPEECH), initial).andExpect(status().isOk());

        ObjectNode request = json.createObjectNode();
        request.putArray("items").add(sample(41, "2019-01-01", 6, "11:00:00"))
                .add(sample(42, "2019-01-01", 90, "12:00:00")).add(sample(43, "2019-01-01", 9, "12:00:00"))
                .add(sample(41, "2019-01-02", 17, "11:00:00"));
        write(put(SPEECH), request).andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(4))
                .andExpect(jsonPath("$.items[3].id").value("41:2019-01-02"));

        assertThat(jdbc.sql("SELECT message_count FROM speech_daily_stat WHERE user_id=? ORDER BY stat_date")
                .param(eligible).query(Integer.class).list()).containsExactly(80, 17);
        assertThat(jdbc.sql("SELECT count(*) FROM speech_daily_stat WHERE user_id<>?").param(eligible)
                .query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("有效会员的累计进度保留最大观测值，停用会员失败且不影响其后目标")
    void isolatesTaskMembers() throws Exception {
        UUID owner = member(true);
        UUID disabled = member(false);
        UUID task = task(true);
        String path = ADMIN + "incentives/tasks/" + task + "/members/batch-progress";
        ObjectNode request = json.createObjectNode();
        request.putArray("items").addObject().put("userId", disabled.toString()).put("observedValue", 10);
        request.withArray("items").addObject().put("userId", owner.toString()).put("observedValue", 5);

        write(put(path), request).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].errorCode").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.items[1].status").value("SUCCEEDED"));
        request.putArray("items").addObject().put("userId", owner.toString()).put("observedValue", 1);
        write(put(path), request).andExpect(status().isOk());

        assertThat(jdbc.sql("SELECT current_value FROM user_task_progress WHERE task_id=?").param(task)
                .query(Integer.class).list()).containsExactly(5);
        assertThat(jdbc.sql("SELECT status FROM user_task_progress WHERE user_id=? AND task_id=?").params(owner, task)
                .query(String.class).single()).isEqualTo("CLAIMABLE");
    }

    @Test
    @DisplayName("已结束日补结重放保持成功且仅审计一次，仍开放的 UTC 日返回单项冲突")
    void replaysOnlyClosedDays() throws Exception {
        LocalDate today = LocalDate.now(clock);
        LocalDate closed = today.minusDays(40);
        ObjectNode request = json.createObjectNode().set("statDates", json.valueToTree(List.of(today, closed)));
        String path = "incentives/rankings/batch-settle";

        batch(path, request).andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(1));
        batch(path, request).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(closed.toString()))
                .andExpect(jsonPath("$.items[0].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.items[1].errorCode").value("CONFLICT"));

        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE action=? AND target_id=?")
                .params(IncentiveAudit.RANKING_SETTLED.code(), closed.toString()).query(Integer.class).single())
                .isOne();
        assertThat(jdbc.sql("SELECT count(*) FROM speech_settlement_day WHERE stat_date=?").param(today)
                .query(Integer.class).single()).isZero();
    }

    private UUID bind(long telegramId, boolean active) {
        UUID id = member(active);
        jdbc.sql("""
                INSERT INTO external_identity(id,user_id,provider,external_user_id,external_display_name,verified_at)
                VALUES (gen_random_uuid(),?,'TELEGRAM',?,'会员',now())
                """).params(id, Long.toString(telegramId)).update();
        return id;
    }

    private ObjectNode sample(long telegramId, String date, int count, String time) {
        return json.createObjectNode().put("telegramUserId", telegramId).put("statDate", date)
                .put("messageCount", count)
                .put("sampledAt", date + "T" + time + "Z");
    }
}
