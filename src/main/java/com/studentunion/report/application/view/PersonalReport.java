package com.studentunion.report.application.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.PublishedListingCardSummary;
import com.studentunion.report.domain.review.ReviewStatus;

/** 仅返回给报告作者的状态。已撤下档案的卡片为空，作者仍保有自己的提交记录。 */
public record PersonalReport(UUID reportId, @Nullable PublishedListingCardSummary listing, int valueRating,
        int recommendationRating, String experienceSummary, boolean anonymous, int evidenceCount, ReviewStatus reviewStatus,
        @Nullable String rejectionReason, Instant createdAt, @Nullable Instant publishedAt) {
}
