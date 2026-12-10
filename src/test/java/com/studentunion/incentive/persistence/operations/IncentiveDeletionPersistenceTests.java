package com.studentunion.incentive.persistence.operations;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.incentive.application.IncentiveAudit;
import com.studentunion.incentive.application.operations.ActivityAdminService;
import com.studentunion.incentive.application.operations.TaskAdminService;
import com.studentunion.incentive.application.operations.TaskSettings;
import com.studentunion.incentive.application.operations.view.IncentiveConfigRevision;
import com.studentunion.incentive.domain.activity.ActivityContent;
import com.studentunion.incentive.domain.task.TaskRule;
import com.studentunion.incentive.infrastructure.operations.IncentiveConfigReader;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@DirtiesContext
@WithMockUser(username = "00000000-0000-0000-0000-000000000124", roles = "ADMIN")
@DisplayName("激励活动和任务受控删除")
class IncentiveDeletionPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    @Autowired
    ActivityAdminService activities;
    @Autowired
    TaskAdminService tasks;
    @Autowired
    IncentiveConfigReader reads;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    TransactionTemplate transactions;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("草稿与归档活动允许删除，原因、版本和标题同事务留存")
    void inactiveActivity(boolean archive) {
        IncentiveConfigRevision draft = draftActivity();
        UUID id = UUID.fromString(draft.id());
        long version = archive ? activities.archive(id, draft.version()).version() : draft.version();

        activities.delete(id, version, "重复配置");

        assertThatThrownBy(() -> reads.activity(id)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(jdbc.sql("""
                SELECT detail_json->>'version' FROM admin_audit_log WHERE action=? AND target_id=?
                   AND reason='重复配置' AND detail_json->>'title'='冬季活动'
                """)
                .params(IncentiveAudit.ACTIVITY_DELETED.code(), id.toString()).query(Long.class).single())
                .isEqualTo(version);
    }

    @Test
    @DisplayName("外层事务回滚时同时恢复活动并撤销删除审计")
    void rollsBackActivityAndAudit() {
        IncentiveConfigRevision draft = draftActivity();
        UUID id = UUID.fromString(draft.id());

        transactions.executeWithoutResult(transaction -> {
            activities.delete(id, draft.version(), "待复核");
            transaction.setRollbackOnly();
        });

        assertThat(reads.activity(id).version()).isEqualTo(draft.version());
        assertThat(deletionCount(id)).isZero();
    }

    @Test
    @DisplayName("发布中的活动返回冲突并保留原发布版本")
    void publishedActivity() {
        IncentiveConfigRevision draft = draftActivity();
        UUID id = UUID.fromString(draft.id());
        long version = activities.publish(id, draft.version()).version();

        assertThatThrownBy(() -> activities.delete(id, version, "重复配置")).isInstanceOf(ConflictException.class);

        assertThat(reads.activity(id).version()).isEqualTo(version);
        assertThat(deletionCount(id)).isZero();
    }

    @Test
    @DisplayName("无进度的停用任务连同原编码和原因登记删除")
    void disabledTask() {
        IncentiveConfigRevision task = task(false);
        UUID id = UUID.fromString(task.id());
        String code = reads.task(id).code();

        tasks.delete(id, task.version(), "重复配置");

        assertThatThrownBy(() -> reads.task(id)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(jdbc.sql("""
                SELECT detail_json->>'code' FROM admin_audit_log WHERE action=? AND target_id=?
                   AND reason='重复配置' AND detail_json->>'title'='阅读任务'
                """)
                .params(IncentiveAudit.TASK_DELETED.code(), task.id()).query(String.class).single()).isEqualTo(code);
    }

    @Test
    @DisplayName("已重新启用的任务不能按旧停用版本删除")
    void staleTask() {
        IncentiveConfigRevision task = task(false);
        UUID id = UUID.fromString(task.id());
        long version = tasks.status(id, task.version(), true).version();

        assertThatThrownBy(() -> tasks.delete(id, task.version(), "重复配置"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("版本");

        assertThat(reads.task(id).version()).isEqualTo(version);
        assertThat(deletionCount(id)).isZero();
    }

    @Test
    @DisplayName("启用中的任务要求先停用")
    void enabledTask() {
        IncentiveConfigRevision task = task(true);
        UUID id = UUID.fromString(task.id());

        assertThatThrownBy(() -> tasks.delete(id, task.version(), "重复配置"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("停用");

        assertThat(reads.task(id).enabled()).isTrue();
        assertThat(deletionCount(id)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"IN_PROGRESS", "CLAIMED"})
    @DisplayName("停用任务已有进行中或已领取记录时保留任务与历史进度")
    void preservesProgress(String status) {
        IncentiveConfigRevision task = task(false);
        UUID id = UUID.fromString(task.id());
        jdbc.sql("""
                INSERT INTO user_task_progress(user_id,task_id,current_value,status,claimed_at)
                VALUES (gen_random_uuid(),?,1,?,CASE WHEN ?='CLAIMED' THEN now() END)
                """).params(id, status, status).update();

        assertThatThrownBy(() -> tasks.delete(id, task.version(), "重复配置"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("会员进度");

        assertThat(reads.task(id).version()).isEqualTo(task.version());
        assertThat(jdbc.sql("SELECT status FROM user_task_progress WHERE task_id=?").param(id).query(String.class)
                .single())
                .isEqualTo(status);
        assertThat(deletionCount(id)).isZero();
    }

    private int deletionCount(UUID id) {
        return jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE action IN (?,?) AND target_id=?")
                .params(IncentiveAudit.TASK_DELETED.code(), IncentiveAudit.ACTIVITY_DELETED.code(), id.toString())
                .query(Integer.class).single();
    }

    private IncentiveConfigRevision draftActivity() {
        return activities.create(
                new ActivityContent("冬季活动", "简介", "正文", null, Instant.EPOCH, Instant.EPOCH.plusSeconds(3600)), 0);
    }

    private IncentiveConfigRevision task(boolean enabled) {
        return tasks.create(
                new TaskSettings(UUID.randomUUID().toString(), "阅读任务", "读书", new TaskRule(2, 1, 0), enabled, 0));
    }
}
