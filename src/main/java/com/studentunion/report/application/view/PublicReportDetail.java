package com.studentunion.report.application.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** 经档案和报告双重可见性检查的公开详情，私有凭证与审核反馈均不进入响应。 */
public record PublicReportDetail(UUID id, ReportListing listing, boolean pinned, boolean verifiedEvidence, Instant publishedAt,
        int valueRating, int recommendationRating, String experienceText, @Nullable String heightLabel, String ageBracket,
        @Nullable String bodyTypeLabel, @Nullable String photoSimilarityLabel, List<String> serviceItems,
        boolean anonymous, @Nullable ReportAuthor author, @Nullable String weightLabel, PublicVerification verification) {
}
