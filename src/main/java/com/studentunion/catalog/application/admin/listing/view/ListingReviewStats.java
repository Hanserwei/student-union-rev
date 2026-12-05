package com.studentunion.catalog.application.admin.listing.view;

/**
 * 当前授权城市中等待核验、已核验待发布与合规撤销的档案数量。
 *
 * @param pendingCount 授权城市内当前等待合规核验的档案数
 * @param verifiedUnpublishedCount 授权城市内已通过核验、尚未处于发布状态的档案数
 * @param revokedCount 授权城市内合规资格已撤销的档案数
 */
public record ListingReviewStats(
        long pendingCount,
        long verifiedUnpublishedCount,
        long revokedCount) {
}
