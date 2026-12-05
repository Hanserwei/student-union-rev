package com.studentunion.shared.system;

/**
 * 同一数据库快照内的投递健康计数，观察窗口以服务端时钟为准。
 *
 * @param incompleteCount 完成时间仍为空的发布记录总数
 * @param failedCount 未完成且状态为 FAILED 的发布数
 * @param processingCount 未完成且监听器已开始处理的发布数
 * @param stalePublishedCount PUBLISHED 或 RESUBMITTED 中最近一次投递距今超过五分钟的未完成数
 * @param completedLast24hCount 过去 24 小时内按 UTC 完成时间计入的成功发布数
 */
public record PublicationStats(
        long incompleteCount,
        long failedCount,
        long processingCount,
        long stalePublishedCount,
        long completedLast24hCount) {}
