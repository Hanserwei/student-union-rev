package com.studentunion.media.application.admin.view;

/** 同一数据库快照、同一 UTC 时刻的任务积压、待销毁资产及最近一日拒绝量。 */
public record MediaOpsStats(long pendingJobCount, long processingJobCount, long failedJobCount,
        long expiredPendingPurgeCount, long orphanPendingPurgeCount, long deniedAccessLast24hCount) {}
