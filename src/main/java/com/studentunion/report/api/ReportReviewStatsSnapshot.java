package com.studentunion.report.api;

/**
 * 审核员本次获准处理的单个城市的报告统计。
 *
 * @param pendingCount 等待审核的报告数
 * @param pendingWithEvidenceCount 待审报告中投稿时附有凭证的份数
 * @param approvedTodayCount UTC 当日发生的通过决策数，后续撤销不冲减
 * @param revokedCount 合规结论已撤销的报告数
 */
public record ReportReviewStatsSnapshot(
        long pendingCount,
        long pendingWithEvidenceCount,
        long approvedTodayCount,
        long revokedCount) {}
