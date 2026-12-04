package com.studentunion.shared.system;

/** 同一数据库快照内的投递健康计数，观察窗口以服务端时钟为准。 */
public record PublicationStats(long incompleteCount, long failedCount, long processingCount,
        long stalePublishedCount, long completedLast24hCount) {}
