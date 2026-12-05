package com.studentunion.catalog.application.admin.listing.view;

/**
 * 工作台按发布、合规与营业三个独立维度汇总档案，已发布专区单独计数。
 *
 * @param totalListings 所选城市范围内全部发布及核验状态的档案总数
 * @param publishedListings 发布状态为 PUBLISHED 的档案数
 * @param draftListings 发布状态为 DRAFT 的档案数
 * @param unpublishedListings 发布状态为 UNPUBLISHED 的档案数
 * @param pendingComplianceListings 资料仍在等待合规核验的档案数
 * @param revokedListings 最近的合规结论已撤销的档案数
 * @param openAvailabilityListings 营业状态为 OPEN 的档案数，按独立于发布状态的营业口径统计
 * @param publishedCollections 同一查询范围内已发布的专区数
 */
public record AdminListingStats(
        long totalListings,
        long publishedListings,
        long draftListings,
        long unpublishedListings,
        long pendingComplianceListings,
        long revokedListings,
        long openAvailabilityListings,
        long publishedCollections) {}
