package com.studentunion.media.api;

/**
 * 两类凭证队列的清理回执。同一份凭证只计入实际销毁它的队列。
 *
 * @param purgedExpiredCount 本轮已提交的到期凭证销毁数
 * @param purgedOrphanCount 本轮已提交的超时未认领凭证销毁数，未启用时为零
 * @param hasMoreExpired 清理结束后是否仍有已到期的待销毁凭证
 * @param hasMoreOrphans 清理结束后是否仍有超时未认领凭证，即使未启用该队列也会查询
 */
public record MediaPurgeSnapshot(
        int purgedExpiredCount,
        int purgedOrphanCount,
        boolean hasMoreExpired,
        boolean hasMoreOrphans) {}
