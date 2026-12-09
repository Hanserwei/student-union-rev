package com.studentunion.incentive.persistence;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.shared.batch.VersionedTarget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("激励运营批量变更的版本与历史记录")
class IncentiveConfigBatchPersistenceTests extends IncentiveBatchHttp {
    @ParameterizedTest
    @CsvSource({"publish,PUBLISHED", "archive,ARCHIVED"})
    @DisplayName("活动过期版本不能上下架，其他草稿返回已保存的新版本")
    void changesActivityPublication(String action, String expected) throws Exception {
        UUID stale = activity("DRAFT");
        UUID current = activity("DRAFT");

        batch("incentives/activities/batch-" + action, json.createObjectNode(),
                List.of(new VersionedTarget<>(stale, 9L), target(current))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT")).andExpect(jsonPath("$.items[1].version").value(1));

        assertThat(publication(current)).isEqualTo(expected);
        assertThat(publication(stale)).isEqualTo("DRAFT");
    }

    @Test
    @DisplayName("已发布的活动不可删除，已归档的活动可在同批删除")
    void deletesArchivedActivity() throws Exception {
        UUID published = activity("PUBLISHED");
        UUID archived = activity("ARCHIVED");

        batch("incentives/activities/batch-delete", json.createObjectNode().put("reason", "清理"),
                List.of(target(published), target(archived))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT")).andExpect(jsonPath("$.items[1].status").value("SUCCEEDED"));

        assertThat(publication(published)).isEqualTo("PUBLISHED");
        assertThat(jdbc.sql("SELECT id FROM incentive_activity WHERE id=?").param(archived).query(UUID.class).list()).isEmpty();
    }

    @Test
    @DisplayName("任务仅按已读版本切换启停")
    void changesTaskStatus() throws Exception {
        UUID id = task(false);

        batch("incentives/tasks/batch-status", json.createObjectNode().put("enabled", true), List.of(target(id)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].version").value(1));
        assertThat(jdbc.sql("SELECT enabled FROM incentive_task WHERE id=?").param(id).query(Boolean.class).single()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"IN_PROGRESS", "CLAIMED"})
    @DisplayName("存在进度或领取记录的停用任务保留，只有无记录的停用任务可批量删除")
    void preservesTaskHistory(String progressStatus) throws Exception {
        UUID enabled = task(true);
        UUID used = task(false);
        UUID unused = task(false);
        jdbc.sql("""
                INSERT INTO user_task_progress(user_id,task_id,status,claimed_at)
                VALUES (gen_random_uuid(),?,?,CASE WHEN ?='CLAIMED' THEN now() END)
                """).params(used, progressStatus, progressStatus).update();

        batch("incentives/tasks/batch-delete", json.createObjectNode().put("reason", "规则清理"),
                List.of(target(enabled), target(used), target(unused))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT")).andExpect(jsonPath("$.items[1].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[2].status").value("SUCCEEDED"));

        assertThat(jdbc.sql("SELECT id FROM incentive_task WHERE id IN (:ids)").param("ids", List.of(used, enabled, unused))
                .query(UUID.class).list()).containsExactlyInAnyOrder(enabled, used);
        assertThat(jdbc.sql("SELECT status FROM user_task_progress WHERE task_id=?").param(used).query(String.class).single()).isEqualTo(progressStatus);
    }

    private UUID activity(String status) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO incentive_activity(id,title,summary,body,starts_at,ends_at,publish_status)
                VALUES (?,'活动','简介','详情',now(),now()+interval '1 day',?)
                """).params(id, status).update();
        return id;
    }

    private String publication(UUID id) {
        return jdbc.sql("SELECT publish_status FROM incentive_activity WHERE id=?").param(id).query(String.class).single();
    }
}
