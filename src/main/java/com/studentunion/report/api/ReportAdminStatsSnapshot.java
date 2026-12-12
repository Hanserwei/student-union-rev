package com.studentunion.report.api;

/**
 * 指定运营范围内的审核与合规统计。曾通过后撤销合规的报告同时计入通过和撤销两项。
 *
 * @param pendingCount 仍在等待审核的报告数
 * @param pendingWithEvidenceCount 待审报告中投稿时附有凭证的份数
 * @param approvedCount 审核结论为通过的报告数
 * @param approvedTodayCount UTC 当日发生的通过决策数，包含其后被撤销的报告
 * @param rejectedCount 审核结论为驳回的报告数
 * @param revokedCount 合规结论已撤销的报告数
 */
public record ReportAdminStatsSnapshot(
        long pendingCount,
        long pendingWithEvidenceCount,
        long approvedCount,
        long approvedTodayCount,
        long rejectedCount,
        long revokedCount) {}
