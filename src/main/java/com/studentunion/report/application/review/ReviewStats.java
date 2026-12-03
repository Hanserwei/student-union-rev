package com.studentunion.report.application.review;

/** 本城审核工作量。今日通过数按 UTC 自然日内发生的通过决策统计，后续撤销仍计入当日工作量。 */
public record ReviewStats(long pendingCount, long pendingWithEvidenceCount, long approvedTodayCount, long revokedCount) {
}
