package com.studentunion.media.application.admin.view;

/**
 * 同一数据库快照、同一 UTC 时刻的任务积压、待销毁资产及最近一日拒绝量。
 *
 * @param pendingJobCount 等待处理的私有凭证任务数
 * @param processingJobCount 已经进入处理中的私有凭证任务数
 * @param failedJobCount 已失败的私有凭证任务数
 * @param expiredPendingPurgeCount 已到保留期且尚未销毁的私有凭证数
 * @param orphanPendingPurgeCount 超出未认领时限且尚未销毁的私有凭证数
 * @param deniedAccessLast24hCount 截至统计时刻最近 24 小时内被拒绝的凭证访问次数
 */
public record MediaOpsStats(
        long pendingJobCount,
        long processingJobCount,
        long failedJobCount,
        long expiredPendingPurgeCount,
        long orphanPendingPurgeCount,
        long deniedAccessLast24hCount) {}
