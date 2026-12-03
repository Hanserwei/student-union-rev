package com.studentunion.report.application.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** 档案公开报告卡片。匿名或游客来源时省略作者字段。 */
public record PublicReportSummary(UUID id, boolean pinned, boolean verifiedEvidence, Instant publishedAt, int valueRating,
        int recommendationRating, String experienceSummary, boolean anonymous, @Nullable ReportAuthor author) {
}
