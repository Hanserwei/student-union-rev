package com.studentunion.catalog.api;

/**
 * 同一管理范围的档案和专区统计，发布、核验和营业状态分别计数。
 *
 * @param totalListings 全部生命周期状态的档案总数
 * @param publishedListings 已发布的档案数
 * @param draftListings 尚为草稿的档案数
 * @param unpublishedListings 已下架的档案数
 * @param pendingComplianceListings 当前等待合规核验的档案数
 * @param revokedListings 合规核验已撤销的档案数
 * @param openAvailabilityListings 营业标记为 OPEN 的档案数，包含尚未发布的档案
 * @param publishedCollections 已发布的专区数
 */
public record CatalogAdminStatsSnapshot(
        long totalListings,
        long publishedListings,
        long draftListings,
        long unpublishedListings,
        long pendingComplianceListings,
        long revokedListings,
        long openAvailabilityListings,
        long publishedCollections) {}
