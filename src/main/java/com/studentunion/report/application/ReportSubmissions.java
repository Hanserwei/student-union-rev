package com.studentunion.report.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.PublicListingLookup;
import com.studentunion.catalog.PublishedListingRef;
import com.studentunion.media.ReviewEvidenceClaim;
import com.studentunion.media.ReviewEvidencePort;
import com.studentunion.report.application.view.SubmissionReceipt;
import com.studentunion.report.domain.Report;
import com.studentunion.report.domain.ReportRepository;
import com.studentunion.report.domain.form.ReportContent;
import com.studentunion.report.infrastructure.ReportEvidenceLinks;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;

/** 报告、私有凭证归属及顺序使用同一事务；任一认领失败均回滚整篇提交。 */
@Service
public class ReportSubmissions {
    private final PublicListingLookup listings;
    private final ReviewEvidencePort evidences;
    private final ReportRepository reports;
    private final ReportEvidenceLinks links;
    private final Clock clock;

    ReportSubmissions(PublicListingLookup listings, ReviewEvidencePort evidences, ReportRepository reports,
            ReportEvidenceLinks links, Clock clock) {
        this.listings = listings;
        this.evidences = evidences;
        this.reports = reports;
        this.links = links;
        this.clock = clock;
    }

    /** 验证档案可见性后创建待审报告。只有已认证的站内主体可取得奖励资格。 */
    @Transactional
    public SubmissionReceipt submit(CityCode city, String displayCode, CurrentUser actor, boolean anonymous,
            ReportContent content, List<ReviewEvidenceClaim> claims) {
        PublishedListingRef listing = listings.requirePublished(city, displayCode);
        UUID author = actor.principalId() == null ? null : UUID.fromString(actor.principalId());
        Report report = Report.submit(city, listing.listingId(), author, anonymous, content, claims.size());
        Instant now = clock.instant();

        report.recordSubmission(listing.displayCode(), now);
        reports.save(report);
        if (!claims.isEmpty()) {
            evidences.bindToReport(report.id(), claims, author, listing.cityCode());
            links.append(report.id(), claims.stream().map(ReviewEvidenceClaim::assetId).toList(), now);
        }

        return new SubmissionReceipt(report.id(), listing.displayCode(), report.reviewStatus(),
                actor.isAuthenticated(), claims.size(), now);
    }
}
