package com.studentunion.report.application;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.ListingIdentitySummary;
import com.studentunion.catalog.ListingReferenceLookup;
import com.studentunion.media.ReviewEvidencePort;
import com.studentunion.report.application.admin.AdminReportStats;
import com.studentunion.report.application.review.ReviewEventView;
import com.studentunion.report.application.review.ReviewQueueFilter;
import com.studentunion.report.application.review.ReviewStats;
import com.studentunion.report.application.view.ReviewQueueItem;
import com.studentunion.report.application.view.ReviewReportDetail;
import com.studentunion.report.domain.Report;
import com.studentunion.report.domain.ReportRepository;
import com.studentunion.report.domain.review.ReviewStatus;
import com.studentunion.report.infrastructure.ReviewQueueReader;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.ReviewCityAuthorizer;

/** 授权审核员按报告归属城市查看原文与历史核验结果，队列及总数使用同一快照。 */
@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class ReviewReadService {
    private final ReviewQueueReader queue;
    private final ReviewCityAuthorizer authorization;
    private final ReportRepository reports;
    private final ReviewEvidencePort evidence;
    private final ListingReferenceLookup listings;

    ReviewReadService(ReviewQueueReader queue, ReviewCityAuthorizer authorization, ReportRepository reports,
            ReviewEvidencePort evidence, ListingReferenceLookup listings) {
        this.queue = queue;
        this.authorization = authorization;
        this.reports = reports;
        this.evidence = evidence;
        this.listings = listings;
    }

    /** 保留只读待办的应用入口，以原有的待审条件读取同一工作台快照。 */
    public PageResult<ReviewQueueItem> pending(CityCode city, CurrentUser actor, PageQuery page) {
        return list(city, actor, new ReviewQueueFilter(ReviewStatus.PENDING_REVIEW, null, null, null, null), page);
    }

    /** 按提交时间显示筛选后的本城队列，越城无权读取总数。 */
    public PageResult<ReviewQueueItem> list(CityCode city, CurrentUser actor, ReviewQueueFilter filter,
            PageQuery page) {
        authorization.requireReview(actor, city);
        return queue.list(city, filter, page);
    }

    /** 返回授权城市的当前待办及 UTC 自然日通过量。 */
    public ReviewStats stats(CityCode city, CurrentUser actor) {
        authorization.requireReview(actor, city);
        AdminReportStats stats = queue.stats(city);
        return new ReviewStats(stats.pendingCount(), stats.pendingWithEvidenceCount(), stats.approvedTodayCount(),
                stats.revokedCount());
    }

    /** 返回目标报告的决策流水。异城或不存在的目标统一返回 404。 */
    public List<ReviewEventView> events(UUID id, CityCode city, CurrentUser actor) {
        requireReport(id, city, actor);
        return queue.events(city, id);
    }

    /** 读取指定报告的原文与尚未过期的凭证元数据，并写入访问审计。 */
    @Transactional(isolation = Isolation.REPEATABLE_READ, noRollbackFor = ResourceNotFoundException.class)
    public ReviewReportDetail detail(UUID id, CityCode city, CurrentUser actor) {
        Report report = requireReport(id, city, actor);
        ListingIdentitySummary listing = Objects.requireNonNull(
                listings.findIdentities(List.of(report.listingId())).get(report.listingId()), "报告引用的档案缺失");
        return new ReviewReportDetail(
                id,
                report.listingId(),
                report.reviewStatus(),
                report.content(),
                evidence.listReportEvidencesForReviewer(id, actor, city),

                report.complianceStatus(),
                report.pinned(),
                Objects.requireNonNull(report.version()),

                listing.displayCode(),
                listing.stageName(),
                report.anonymous(),
                report.guestSubmission(),

                report.hasVerifiedEvidence(),
                report.authorizedMediaBonus(),
                report.verifiedAt(),
                report.publicVerifierLabel(),

                report.rejectionReason(),
                report.publishedAt(),
                Objects.requireNonNull(report.createdAt()));
    }

    private Report requireReport(UUID id, CityCode city, CurrentUser actor) {
        authorization.requireReview(actor, city);
        return reports.findByIdAndCityCode(id, city)
                .orElseThrow(() -> new ResourceNotFoundException("审核范围内没有该报告"));
    }
}
