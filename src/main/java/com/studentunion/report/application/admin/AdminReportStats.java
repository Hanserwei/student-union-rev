package com.studentunion.report.application.admin;

/** 报告现状和 UTC 当日审核工作量；撤销合规的报告仍计入历史已通过总数。 */
public record AdminReportStats(long pendingCount, long pendingWithEvidenceCount, long approvedCount,
        long approvedTodayCount, long rejectedCount, long revokedCount) {}
