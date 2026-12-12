package com.studentunion.catalog.api;

/**
 * 本次审核授权覆盖的单个城市的档案核验统计。
 *
 * @param pendingCount 当前等待核验的档案数
 * @param verifiedUnpublishedCount 已通过核验但当前未发布的档案数
 * @param revokedCount 合规核验已撤销的档案数
 */
public record CatalogReviewStatsSnapshot(
        long pendingCount,
        long verifiedUnpublishedCount,
        long revokedCount) {}
