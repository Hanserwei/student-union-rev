package com.studentunion.media.api;

import java.time.Instant;
import java.util.UUID;

/**
 * 失败列表和重试回执共用的任务摘要。仅以任务标识发起重试，凭证归属详情和故障文本留在媒体模块内。
 *
 * @param jobId 运维任务的稳定标识
 * @param cityCode 凭证所属城市代码
 * @param status 任务当前状态，失败列表为 FAILED，成功重置后为 PENDING
 * @param attempts 当前一轮已经执行的次数，重置后为零
 * @param maxAttempts 每轮自动处理的最大尝试次数
 * @param retentionExpiresAt 凭证保留期的 UTC 截止时刻，到期后不可重试
 * @param updatedAt 任务最近一次更新的 UTC 时刻
 */
public record MediaJobBrief(
        UUID jobId,
        String cityCode,
        String status,
        int attempts,
        int maxAttempts,
        Instant retentionExpiresAt,
        Instant updatedAt) {}
