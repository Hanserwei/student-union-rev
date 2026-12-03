package com.studentunion.report.application.review;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.domain.review.ReviewStatus;

/** 授权城市内的组合筛选，审核状态为空表示包含所有历史状态。 */
public record ReviewQueueFilter(@Nullable ReviewStatus reviewStatus, @Nullable ComplianceStatus complianceStatus,
        @Nullable UUID listingId, @Nullable Boolean hasEvidence, @Nullable Boolean pinned) {
}
