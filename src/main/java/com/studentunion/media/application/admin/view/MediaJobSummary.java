package com.studentunion.media.application.admin.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 私有凭证任务与资产状态的运维快照。错误字段仅显示服务端固定的故障类别。
 *
 * @param jobId 本次私有媒体处理任务的标识
 * @param assetId 任务所处理的私有凭证资产标识
 * @param jobType 私有凭证清洗与生成预览的任务类型
 * @param status 处理任务的生命周期状态，用于判断能否人工重试
 * @param attempts 自创建或最近一次人工重置后已执行的次数
 * @param maxAttempts 本轮允许执行的最大次数，达到上限后失败任务停止自动重试
 * @param lastError 最近一次失败的可公开故障类别，无已记录故障时为空
 * @param nextRunAt 调度器可领取该待处理任务的最早 UTC 时间
 * @param cityCode 私有凭证归属站点的城市代码
 * @param boundReportId 已认领凭证的报告 UUID，尚未绑定时为空
 * @param assetProcessingStatus 凭证资产自身的处理状态，READY 表示预览可供核验
 * @param retentionExpiresAt 私有凭证保留期的 UTC 截止时间，到期后可销毁
 * @param purgedAt 私有凭证文件实际销毁的 UTC 时间，尚未销毁时为空
 * @param createdAt 处理任务入队的 UTC 时间
 * @param updatedAt 任务最近一次状态或调度信息更新的 UTC 时间
 */
public record MediaJobSummary(
        UUID jobId,
        UUID assetId,
        String jobType,
        MediaJobStatus status,
        int attempts,
        int maxAttempts,
        @Nullable String lastError,
        Instant nextRunAt,
        String cityCode,
        @Nullable UUID boundReportId,
        String assetProcessingStatus,
        Instant retentionExpiresAt,
        @Nullable Instant purgedAt,
        Instant createdAt,
        Instant updatedAt) {}
