package com.studentunion.media.application.admin.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** 私有凭证任务与资产状态的运维快照。错误字段仅显示服务端固定的故障类别。 */
public record MediaJobSummary(UUID jobId, UUID assetId, String jobType, MediaJobStatus status, int attempts,
        int maxAttempts, @Nullable String lastError, Instant nextRunAt, String cityCode, @Nullable UUID boundReportId,
        String assetProcessingStatus, Instant retentionExpiresAt, @Nullable Instant purgedAt,
        Instant createdAt, Instant updatedAt) {}
