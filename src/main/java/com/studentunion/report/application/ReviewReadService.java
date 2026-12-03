package com.studentunion.report.application;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.media.ReviewEvidencePort;
import com.studentunion.report.application.view.ReviewQueueItem;
import com.studentunion.report.application.view.ReviewReportDetail;
import com.studentunion.report.domain.Report;
import com.studentunion.report.domain.ReportRepository;
import com.studentunion.report.infrastructure.ReviewQueueReader;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.ReviewCityAuthorization;

/** 只允许服务端授权城市中的审核员查看待审原文，队列及总数使用同一快照。 */
@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class ReviewReadService {
    private final ReviewQueueReader queue;
    private final ReviewCityAuthorization authorization;
    private final ReportRepository reports;
    private final ReviewEvidencePort evidence;

    ReviewReadService(ReviewQueueReader queue, ReviewCityAuthorization authorization, ReportRepository reports,
            ReviewEvidencePort evidence) {
        this.queue = queue;
        this.authorization = authorization;
        this.reports = reports;
        this.evidence = evidence;
    }

    /** 按提交时间返回本城待审报告，跨城无权读取数量。 */
    public PageResult<ReviewQueueItem> pending(CityCode city, CurrentUser actor, PageQuery page) {
        requireAssignment(city, actor);
        return queue.pending(city, page);
    }

    /** 读取指定报告的原文与尚未过期的凭证元数据，并写入访问审计。 */
    public ReviewReportDetail detail(UUID id, CityCode city, CurrentUser actor) {
        requireAssignment(city, actor);
        Report report = reports.findByIdAndCityCode(id, city)
                .orElseThrow(() -> new ResourceNotFoundException("审核范围内没有该报告"));
        return new ReviewReportDetail(id, report.listingId(), report.reviewStatus(), report.content(),
                evidence.listReportEvidencesForReviewer(id, actor, city));
    }

    private void requireAssignment(CityCode city, CurrentUser actor) {
        if (!authorization.mayReview(actor, city)) {
            throw new ForbiddenException("当前主体没有本城审核权限");
        }
    }
}
