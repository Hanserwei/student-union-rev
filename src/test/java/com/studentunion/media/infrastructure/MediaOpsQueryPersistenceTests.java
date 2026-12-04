package com.studentunion.media.infrastructure;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.media.application.ReviewEvidenceUpload;
import com.studentunion.shared.domain.CityCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("凭证运维只读快照与审计窗口")
class MediaOpsQueryPersistenceTests extends MediaOpsFixture {
    @Test
    @DisplayName("任务查询按资产、城市及状态收窄并屏蔽历史自由文本中的存储路径")
    void redactedJobs() throws Exception {
        ReviewEvidenceUpload upload = upload(CD);
        failJob(job(upload));
        upload(new CityCode("cq"));
        String response = read(get(BASE + "/jobs").param("status", "FAILED").param("assetId", upload.assetId().toString())
                .param("cityCode", "cd").header("X-City-Code", "cq"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].assetId").value(upload.assetId().toString()))
                .andExpect(jsonPath("$.items[0].lastError").value("凭证读取或重编码失败"))
                .andReturn().getResponse().getContentAsString();

        assertThat(response).doesNotContain("/private/storage", "objectKey", "object_key", "claimTokenHash",
                "claim_token_hash", original(upload).getFileName().toString(), upload.claimToken());
    }

    @Test
    @DisplayName("访问流水按对象、操作人、城市、动作、拒绝结果和半开时间窗口检索")
    void auditWindow() throws Exception {
        UUID asset = UUID.randomUUID();
        UUID report = UUID.randomUUID();
        Instant start = NOW.minusSeconds(10);
        UUID first = log(asset, report, "cd", start, false);
        UUID second = log(asset, report, "cd", NOW.minusSeconds(1), false);
        log(asset, report, "cd", NOW, false);
        log(asset, report, "cd", start.minusSeconds(1), false);
        log(asset, report, "cd", start, true);
        log(asset, report, "cq", start, false);
        log(UUID.randomUUID(), report, "cd", start, false);

        read(get(BASE + "/audit-logs").param("assetId", asset.toString()).param("reportId", report.toString())
                .param("actorUserId", ADMIN.toString()).param("cityCode", "cd").param("action", "READ_CONTENT")
                .param("granted", "false").param("from", start.toString()).param("to", NOW.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].id").value(second.toString()))
                .andExpect(jsonPath("$.items[1].id").value(first.toString()))
                .andExpect(jsonPath("$.items[0].actorRoles[0]").value("ADMIN"))
                .andExpect(jsonPath("$.items[0].reason").value("已拒绝"));
    }

    @Test
    @DisplayName("显式城市的凭证统计在保留期、孤立年龄和最近一日边界按同一时钟计算")
    void snapshotStats() throws Exception {
        ReviewEvidenceUpload expired = upload(CD);
        expire(expired);
        ReviewEvidenceUpload orphan = upload(CD);
        ageOrphan(orphan);
        failJob(job(orphan));
        UUID processing = job(upload(CD));
        jdbc.sql("UPDATE media_processing_job SET status='PROCESSING' WHERE id=?").param(processing).update();
        upload(new CityCode("cq"));
        UUID report = UUID.randomUUID();
        Instant yesterday = NOW.minus(Duration.ofDays(1));
        log(expired.assetId(), report, "cd", yesterday, false);
        log(expired.assetId(), report, "cd", yesterday.minusSeconds(1), false);
        log(expired.assetId(), report, "cd", NOW.plusSeconds(1), false);
        log(expired.assetId(), report, "cq", NOW, false);

        read(get(BASE + "/stats").param("cityCode", CD.value()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pendingJobCount").value(1))
                .andExpect(jsonPath("$.processingJobCount").value(1)).andExpect(jsonPath("$.failedJobCount").value(1))
                .andExpect(jsonPath("$.expiredPendingPurgeCount").value(1))
                .andExpect(jsonPath("$.orphanPendingPurgeCount").value(1))
                .andExpect(jsonPath("$.deniedAccessLast24hCount").value(1));
    }

}
