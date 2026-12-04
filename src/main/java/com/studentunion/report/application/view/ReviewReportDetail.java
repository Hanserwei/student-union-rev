package com.studentunion.report.application.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.media.ReviewEvidenceSummary;
import com.studentunion.report.domain.form.ReportContent;
import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.domain.review.ReviewStatus;

/** 审核工作区的内容快照，附件只携带白名单元数据，文件须单独鉴权。 */
public record ReviewReportDetail(UUID reportId, UUID listingId, ReviewStatus status, ReportContent content,
        List<ReviewEvidenceSummary> evidences, ComplianceStatus complianceStatus, boolean pinned, long version,
        String displayCode, String stageName, boolean anonymous, boolean guestSubmission, boolean hasVerifiedEvidence,
        boolean authorizedMediaBonus, @Nullable Instant verifiedAt, @Nullable String publicVerifierLabel,
        @Nullable String rejectionReason, @Nullable Instant publishedAt, Instant createdAt) {}
