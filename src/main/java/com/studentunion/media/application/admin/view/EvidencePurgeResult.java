package com.studentunion.media.application.admin.view;

/**
 * 每类各自的已提交销毁数，以及批次结束时仍符合条件的资产是否存在。
 *
 * @param purgedExpiredCount 本轮从到期队列实际销毁的凭证数
 * @param purgedOrphanCount 本轮从未认领队列实际销毁的凭证数，与已计入到期队列的资产分别计数
 * @param hasMoreExpired 清理结束后是否仍有到期凭证等待销毁
 * @param hasMoreOrphans 清理结束后是否仍有超时未认领凭证，关闭该队列清理时仍探测
 */
public record EvidencePurgeResult(
        int purgedExpiredCount,
        int purgedOrphanCount,
        boolean hasMoreExpired,
        boolean hasMoreOrphans) {}
