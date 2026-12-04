package com.studentunion.report.infrastructure;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.ListingIdentitySummary;
import com.studentunion.report.application.admin.AdminReportRow;
import com.studentunion.report.application.view.ReviewQueueItem;
import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.domain.review.ReviewStatus;

/** 审核队列与运营分页共用报告行，SQL 已将作者身份收窄为投稿类型。 */
record ReportWorkbenchRow(UUID reportId, UUID listingId, String excerpt, int evidenceCount, Instant createdAt,
        @Nullable Instant publishedAt, ReviewStatus reviewStatus, ComplianceStatus complianceStatus,
        boolean pinned, long version, boolean anonymous, boolean guestSubmission) {

    ReviewQueueItem forReview(ListingIdentitySummary listing) {
        return new ReviewQueueItem(reportId, listingId, excerpt, evidenceCount, createdAt, reviewStatus,
                complianceStatus, pinned, version, listing.displayCode(), listing.stageName(), anonymous, guestSubmission);
    }

    AdminReportRow forAdmin(ListingIdentitySummary listing) {
        return new AdminReportRow(reportId, listing.cityCode().value(), listingId, listing.displayCode(), listing.stageName(),
                reviewStatus, complianceStatus, pinned, evidenceCount, createdAt, publishedAt, version);
    }
}
