package com.studentunion.report.application.view;

import java.time.Instant;
import java.util.UUID;

import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.domain.review.ReviewStatus;

/** 各审核状态的工作台摘要，携带当前版本供下一次决策比较。 */
public record ReviewQueueItem(UUID reportId, UUID listingId, String excerpt, int evidenceCount, Instant createdAt,
        ReviewStatus reviewStatus, ComplianceStatus complianceStatus, boolean pinned, long version,
        String displayCode, String stageName, boolean anonymous, boolean guestSubmission) {}
