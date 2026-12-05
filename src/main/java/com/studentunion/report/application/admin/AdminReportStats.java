package com.studentunion.report.application.admin;

/**
 * 报告现状和 UTC 当日审核工作量；撤销合规的报告仍计入历史已通过总数。
 *
 * @param pendingCount 所选城市范围内仍处于待审状态的报告数
 * @param pendingWithEvidenceCount 待审报告中提交了至少一张凭证的份数
 * @param approvedCount 审核状态为通过的报告数，包括其后已撤销合规的报告
 * @param approvedTodayCount 当前 UTC 自然日内记录的通过决定数，后续撤销仍计入
 * @param rejectedCount 审核状态为驳回的报告数
 * @param revokedCount 当前合规结论已撤销的报告数
 */
public record AdminReportStats(
        long pendingCount,
        long pendingWithEvidenceCount,
        long approvedCount,
        long approvedTodayCount,
        long rejectedCount,
        long revokedCount) {}
