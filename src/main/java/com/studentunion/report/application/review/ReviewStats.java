package com.studentunion.report.application.review;

/**
 * 本城审核工作量。今日通过数按 UTC 自然日内发生的通过决策统计，后续撤销仍计入当日工作量。
 *
 * @param pendingCount 所选城市范围内仍处于待审状态的报告数
 * @param pendingWithEvidenceCount 待审报告中提交了至少一张凭证的份数
 * @param approvedTodayCount 当前 UTC 自然日内记录的通过决定数，后续撤销仍计入
 * @param revokedCount 当前合规结论已撤销的报告数
 */
public record ReviewStats(
        long pendingCount,
        long pendingWithEvidenceCount,
        long approvedTodayCount,
        long revokedCount) {
}
