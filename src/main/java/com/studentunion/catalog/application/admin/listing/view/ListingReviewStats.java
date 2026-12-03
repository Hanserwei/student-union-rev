package com.studentunion.catalog.application.admin.listing.view;

/** 当前授权城市中等待核验、已核验待发布与合规撤销的档案数量。 */
public record ListingReviewStats(long pendingCount, long verifiedUnpublishedCount, long revokedCount) {
}
