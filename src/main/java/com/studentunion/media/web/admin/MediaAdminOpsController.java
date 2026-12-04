package com.studentunion.media.web.admin;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.media.application.admin.EvidenceMaintenance;
import com.studentunion.media.application.admin.MediaJobRetryService;
import com.studentunion.media.application.admin.view.EvidenceAccessAction;
import com.studentunion.media.application.admin.view.EvidenceAccessEntry;
import com.studentunion.media.application.admin.view.EvidenceAccessFilter;
import com.studentunion.media.application.admin.view.EvidencePurgeResult;
import com.studentunion.media.application.admin.view.MediaJobStatus;
import com.studentunion.media.application.admin.view.MediaJobSummary;
import com.studentunion.media.application.admin.view.MediaOpsStats;
import com.studentunion.media.infrastructure.admin.MediaOpsReader;
import com.studentunion.media.infrastructure.admin.MediaOpsStatsReader;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.PageParameters;

@RestController
@RequestMapping("/api/v1/admin/media")
class MediaAdminOpsController {
    private final MediaOpsReader reader;
    private final MediaOpsStatsReader stats;
    private final MediaJobRetryService retries;
    private final EvidenceMaintenance maintenance;
    private final CurrentUserResolver actors;

    MediaAdminOpsController(MediaOpsReader reader, MediaOpsStatsReader stats, MediaJobRetryService retries,
            EvidenceMaintenance maintenance, CurrentUserResolver actors) {
        this.reader = reader;
        this.stats = stats;
        this.retries = retries;
        this.maintenance = maintenance;
        this.actors = actors;
    }

    @GetMapping("/jobs")
    @Operation(summary = "查询凭证处理任务",
            description = "按更新时间和任务 ID 倒序分页。显式 cityCode、状态和资产 ID 同时提供时取交集，省略城市时查询全站。")
    PageResult<MediaJobSummary> mediaJobs(@RequestParam(required = false) @Nullable MediaJobStatus status,
            @RequestParam(required = false) @Nullable String cityCode, @RequestParam(required = false) @Nullable UUID assetId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return reader.jobs(status, city(cityCode), assetId, PageParameters.of(page, size));
    }

    @PostMapping("/jobs/{jobId}/retry")
    @Operation(summary = "重试凭证处理任务",
            description = "有效保留期内且尚未销毁的 FAILED 任务可重置为 PENDING。返回重置后的任务，处理次数从零开始。")
    MediaJobSummary retryMediaJob(@PathVariable UUID jobId, @Valid @RequestBody MediaRetryRequest request) {
        return retries.retry(jobId, request.reason(), actors.resolve());
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "查询凭证访问审计",
            description = "各筛选条件取交集，按发生时间和 ID 倒序分页。UTC 时间窗口为 [from, to)，省略 cityCode 时查询全站。")
    PageResult<EvidenceAccessEntry> mediaAuditLogs(@RequestParam(required = false) @Nullable UUID assetId,
            @RequestParam(required = false) @Nullable UUID reportId, @RequestParam(required = false) @Nullable UUID actorUserId,
            @RequestParam(required = false) @Nullable String cityCode, @RequestParam(required = false) @Nullable EvidenceAccessAction action,
            @RequestParam(required = false) @Nullable Boolean granted, @RequestParam(required = false) @Nullable Instant from,
            @RequestParam(required = false) @Nullable Instant to, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var filter = new EvidenceAccessFilter(assetId, reportId, actorUserId, city(cityCode), action, granted, from, to);
        return reader.auditLogs(filter, PageParameters.of(page, size));
    }

    @PostMapping("/maintenance/purge-expired")
    @Operation(summary = "分批销毁到期及孤立凭证",
            description = "每类独立限制 1 至 200 份，默认 50 份且包含孤立上传。返回实际销毁数与两类队列是否还有候选，跳过的孤立上传也计入 hasMoreOrphans。")
    EvidencePurgeResult purgeExpiredEvidence(@Valid @RequestBody EvidencePurgeRequest request) {
        return maintenance.purge(Objects.requireNonNullElse(request.limit(), 50),
                Objects.requireNonNullElse(request.includeOrphans(), true), request.reason(), actors.resolve());
    }

    @GetMapping("/stats")
    @Operation(summary = "查询私有凭证运维统计",
            description = "按同一 UTC 时点汇总任务状态、到期与超龄未绑定资产及近 24 小时拒绝次数。省略 cityCode 时查询全站。")
    MediaOpsStats mediaOpsStats(@RequestParam(required = false) @Nullable String cityCode) {
        return stats.stats(city(cityCode));
    }

    private static @Nullable CityCode city(@Nullable String code) {
        return code == null ? null : new CityCode(code);
    }
}
