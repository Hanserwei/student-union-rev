package com.studentunion.media.application.admin;

import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

import com.studentunion.media.api.MediaJobBrief;
import com.studentunion.media.api.MediaOpsPort;
import com.studentunion.media.api.MediaPurgeSnapshot;
import com.studentunion.media.api.MediaStatsSnapshot;
import com.studentunion.media.application.admin.view.EvidencePurgeResult;
import com.studentunion.media.application.admin.view.MediaJobStatus;
import com.studentunion.media.application.admin.view.MediaJobSummary;
import com.studentunion.media.application.admin.view.MediaOpsStats;
import com.studentunion.media.infrastructure.admin.MediaOpsReader;
import com.studentunion.media.infrastructure.admin.MediaOpsStatsReader;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.OperationReason;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.security.CurrentUserResolver;

/** 跨模块入口独立校验管理权限，任务重试和逐份清理沿用各自的事务边界。 */
@Service
@PreAuthorize("hasRole(T(com.studentunion.shared.domain.ActorRole).ADMIN.roleName())")
class MediaOpsAdapter implements MediaOpsPort {
    private final MediaOpsStatsReader stats;
    private final MediaOpsReader jobs;
    private final MediaJobRetryService retries;
    private final EvidenceMaintenance maintenance;
    private final CurrentUserResolver actors;

    MediaOpsAdapter(MediaOpsStatsReader stats, MediaOpsReader jobs, MediaJobRetryService retries,
            EvidenceMaintenance maintenance, CurrentUserResolver actors) {
        this.stats = stats;
        this.jobs = jobs;
        this.retries = retries;
        this.maintenance = maintenance;
        this.actors = actors;
    }

    @Override
    public MediaStatsSnapshot stats(@Nullable CityCode city) {
        MediaOpsStats snapshot = stats.stats(city);
        return new MediaStatsSnapshot(snapshot.pendingJobCount(), snapshot.processingJobCount(),
                snapshot.failedJobCount(), snapshot.expiredPendingPurgeCount(), snapshot.orphanPendingPurgeCount(),
                snapshot.deniedAccessLast24hCount());
    }

    @Override
    public PageResult<MediaJobBrief> failedJobs(@Nullable CityCode city, PageQuery page) {
        PageResult<MediaJobSummary> failed = jobs.jobs(MediaJobStatus.FAILED, city, null, page);
        return new PageResult<>(failed.items().stream().map(MediaOpsAdapter::brief).toList(),
                failed.query(), failed.totalElements());
    }

    @Override
    public MediaJobBrief retryJob(UUID jobId, String reason, CurrentUser actor) {
        requireAudit(actor, reason);
        return brief(retries.retry(jobId, reason, actor));
    }

    @Override
    public MediaPurgeSnapshot purgeExpired(int limit, boolean includeOrphans, String reason, CurrentUser actor) {
        requireAudit(actor, reason);
        EvidencePurgeResult result = maintenance.purge(limit, includeOrphans, reason, actor);
        return new MediaPurgeSnapshot(result.purgedExpiredCount(), result.purgedOrphanCount(),
                result.hasMoreExpired(), result.hasMoreOrphans());
    }

    // 清理逐份提交，必须在首份销毁前核对审计身份与原因，避免事后才发现操作无法正确归因。
    private void requireAudit(CurrentUser actor, String reason) {
        if (!actor.equals(actors.resolve())) {
            throw new ForbiddenException("运维操作者与当前管理员不符");
        }
        if (!OperationReason.valid(reason)) {
            throw new BusinessException("运维原因须为 1 至 500 个字符且不能全为空白");
        }
    }

    private static MediaJobBrief brief(MediaJobSummary job) {
        return new MediaJobBrief(job.jobId(), job.cityCode(), job.status().name(), job.attempts(),
                job.maxAttempts(), job.retentionExpiresAt(), job.updatedAt());
    }
}
