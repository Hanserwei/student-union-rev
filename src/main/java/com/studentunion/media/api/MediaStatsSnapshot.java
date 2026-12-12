package com.studentunion.media.api;

/**
 * 同一统计时刻的凭证运维计数。到期和超时未认领的条件可能同时命中一份资产。
 *
 * @param pendingJobCount 等待调度的任务数
 * @param processingJobCount 正在处理的任务数
 * @param failedJobCount 已失败的任务数
 * @param expiredPendingPurgeCount 已到保留期限且尚未销毁的凭证数
 * @param orphanPendingPurgeCount 超时未认领且尚未销毁的凭证数
 * @param deniedAccessLast24hCount 过去 24 小时内被拒绝的凭证访问次数
 */
public record MediaStatsSnapshot(
        long pendingJobCount,
        long processingJobCount,
        long failedJobCount,
        long expiredPendingPurgeCount,
        long orphanPendingPurgeCount,
        long deniedAccessLast24hCount) {}
