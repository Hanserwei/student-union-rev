package com.studentunion.media.infrastructure;

import java.nio.file.Files;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.media.application.MediaAudit;
import com.studentunion.media.application.ReviewEvidenceUpload;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.security.OpaqueTokens;

import static com.studentunion.shared.web.trace.RequestIdFilter.REQUEST_ID_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("凭证重试、分批销毁和绑定约束")
class MediaOpsPersistenceTests extends MediaOpsFixture {
    @Test
    @DisplayName("失败任务恢复完整配额、立即可执行，成功重编码并保留本次操作审计")
    void retryProcessesAgain() throws Exception {
        ReviewEvidenceUpload upload = upload(CD);
        UUID jobId = job(upload);
        failJob(jobId);
        long priorVersion = version(upload);

        write("/jobs/" + jobId + "/retry", REASON)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.attempts").value(0))
                .andExpect(jsonPath("$.lastError").isEmpty())
                .andExpect(jsonPath("$.nextRunAt").value(NOW.toString()))
                .andExpect(jsonPath("$.updatedAt").value(NOW.toString()))
                .andExpect(jsonPath("$.assetProcessingStatus").value("PENDING"))
                .andExpect(jsonPath("$.objectKey").doesNotExist())
                .andExpect(jsonPath("$.claimTokenHash").doesNotExist());
        assertThat(version(upload)).isEqualTo(priorVersion + 1);
        assertThat(jdbc.sql("""
                SELECT count(*) FROM admin_audit_log WHERE actor_user_id=? AND module=?
                  AND target_id=? AND city_code='cd' AND action=? AND reason='人工维护'
                  AND detail_json=jsonb_build_object('jobId',CAST(? AS text),'jobStatus','PENDING')
                """)
                .params(ADMIN, MediaAudit.MODULE, jobId.toString(), MediaAudit.MEDIA_JOB_RETRIED.code(),
                        jobId.toString())
                .query(Integer.class).single()).isOne();

        assertThat(lifecycle.processNext()).isTrue();
        assertThat(jdbc.sql("SELECT status FROM media_processing_job WHERE id=?")
                .param(jobId).query(String.class).single()).isEqualTo("SUCCEEDED");
        assertThat(preview(upload)).isRegularFile();
    }

    @Test
    @DisplayName("勾选重试只恢复有效失败任务，冲突和缺失项保留原状且只为成功项记审计")
    void retriesSelectedJobs() throws Exception {
        UUID pending = job(upload(CD));
        ReviewEvidenceUpload expired = upload(CD);
        UUID expiredJob = job(expired);
        failJob(expiredJob);
        expire(expired);
        UUID valid = job(upload(CD));
        failJob(valid);
        UUID untouched = job(upload(CD));
        failJob(untouched);
        String request = """
                {"reason":"勾选重试","jobIds":["%s","%s","%s","%s"]}
                """.formatted(pending, UUID.randomUUID(), valid, expiredJob);

        String trace = write("/jobs/batch-retry", request).andExpect(status().isOk())
                .andExpect(jsonPath("$.succeededCount").value(1)).andExpect(jsonPath("$.failedCount").value(3))
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].errorCode").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.items[2].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.items[3].errorCode").value("CONFLICT"))
                .andReturn().getResponse().getHeader(REQUEST_ID_HEADER);

        assertThat(jdbc.sql("SELECT id FROM media_processing_job WHERE status='FAILED'").query(UUID.class).list())
                .containsExactlyInAnyOrder(expiredJob, untouched);
        assertThat(jdbc.sql("SELECT status FROM media_processing_job WHERE id=? AND attempts=0").param(valid)
                .query(String.class).single()).isEqualTo("PENDING");
        assertThat(jdbc.sql("SELECT target_id FROM admin_audit_log WHERE trace_id=? AND action=?")
                .params(trace, MediaAudit.MEDIA_JOB_RETRIED.code()).query(String.class).list())
                .containsExactly(valid.toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "PROCESSING", "SUCCEEDED", "PURGED", "EXPIRED"})
    @DisplayName("非失败任务、已销毁资产与恰好到期的资产均拒绝重试")
    void rejectsIneligibleJob(String state) throws Exception {
        ReviewEvidenceUpload upload = upload(CD);
        UUID jobId = job(upload);
        failJob(jobId);
        switch (state) {
            case "PURGED" -> jdbc.sql("UPDATE media_asset SET purged_at=? WHERE id=?")
                    .params(Timestamp.from(NOW), upload.assetId()).update();
            case "EXPIRED" -> jdbc.sql("UPDATE media_asset SET retention_expires_at=? WHERE id=?")
                    .params(Timestamp.from(NOW), upload.assetId()).update();
            default -> jdbc.sql("UPDATE media_processing_job SET status=? WHERE id=?").params(state, jobId).update();
        }

        write("/jobs/" + jobId + "/retry", REASON)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=?")
                .param(jobId.toString()).query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("不存在的任务返回 404")
    void missingJob() throws Exception {
        write("/jobs/" + UUID.randomUUID() + "/retry", REASON).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("分别销毁到期与超龄孤立上传的原件和预览，保留孤立指纹并永久阻断认领")
    void purgeBothQueues() throws Exception {
        ReviewEvidenceUpload expired = upload(CD);
        ReviewEvidenceUpload orphan = upload(CD);
        bind(expired);
        assertThat(lifecycle.processNext()).isTrue();
        assertThat(lifecycle.processNext()).isTrue();
        for (ReviewEvidenceUpload item : List.of(expired, orphan)) {
            assertThat(original(item)).isRegularFile();
            assertThat(preview(item)).isRegularFile();
        }
        expire(expired);
        ageOrphan(orphan);
        String reason = UUID.randomUUID().toString();

        write("/maintenance/purge-expired", "{\"limit\":1,\"reason\":\"" + reason + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purgedExpiredCount").value(1))
                .andExpect(jsonPath("$.purgedOrphanCount").value(1))
                .andExpect(jsonPath("$.hasMoreExpired").value(false))
                .andExpect(jsonPath("$.hasMoreOrphans").value(false));

        for (ReviewEvidenceUpload item : List.of(expired, orphan)) {
            assertThat(original(item)).doesNotExist();
            assertThat(preview(item)).doesNotExist();
        }
        assertThat(jdbc.sql("SELECT count(*) FROM media_asset WHERE purged_at=?")
                .param(Timestamp.from(NOW)).query(Long.class).single()).isEqualTo(2);
        assertThat(jdbc.sql("SELECT count(*) FROM media_processing_job").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT claim_token_hash FROM media_asset WHERE id=?")
                .param(orphan.assetId()).query(String.class).single())
                .isEqualTo(OpaqueTokens.hash(orphan.claimToken()));
        assertThatThrownBy(() -> bind(orphan)).isInstanceOf(ForbiddenException.class);
        assertThat(jdbc.sql("""
                SELECT count(*) FROM admin_audit_log WHERE module=? AND action=?
                  AND actor_user_id=? AND reason=? AND detail_json='{"purgedExpiredCount":1,"purgedOrphanCount":1}'::jsonb
                """)
                .params(MediaAudit.MODULE, MediaAudit.MEDIA_MAINTENANCE_PURGE.code(), ADMIN, reason)
                .query(Integer.class).single()).isOne();
    }

    @Test
    @DisplayName("禁用孤立清理后仍提示真实积压，批次配额不会销毁额外资产")
    void boundedPurge() throws Exception {
        ageOrphan(upload(CD));
        expire(upload(CD));
        expire(upload(CD));

        write("/maintenance/purge-expired", "{\"limit\":1,\"includeOrphans\":false,\"reason\":\"分批清理\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purgedExpiredCount").value(1))
                .andExpect(jsonPath("$.purgedOrphanCount").value(0))
                .andExpect(jsonPath("$.hasMoreExpired").value(true))
                .andExpect(jsonPath("$.hasMoreOrphans").value(true));
    }

    @Test
    @DisplayName("超出孤立扫描阈值但仍有原件时，先取得资产锁的一方可以正常认领")
    void canClaimBeforePurge() throws Exception {
        ReviewEvidenceUpload upload = upload(CD);
        ageOrphan(upload);

        bind(upload);

        assertThat(lifecycle.purgeNextOrphan()).isFalse();
        assertThat(original(upload)).isRegularFile();
    }

    @Test
    @DisplayName("孤立销毁中断后，缺件资产仍留在可续跑队列且无法认领")
    void interruptedOrphanPurge() throws Exception {
        ReviewEvidenceUpload upload = upload(CD);
        ageOrphan(upload);
        assertThat(lifecycle.processNext()).isTrue();
        Files.delete(original(upload));

        assertThatThrownBy(() -> bind(upload)).isInstanceOf(ForbiddenException.class);
        assertThat(lifecycle.purgeNextOrphan()).isTrue();
        assertThat(preview(upload)).doesNotExist();
    }

    @Test
    @DisplayName("正确令牌在保留期截止瞬间也无法认领")
    void cannotClaimExpired() throws Exception {
        ReviewEvidenceUpload upload = upload(CD);
        expire(upload);
        assertThatThrownBy(() -> bind(upload)).isInstanceOf(ForbiddenException.class);
    }

}
