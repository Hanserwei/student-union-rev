package com.studentunion.report.application;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.report.domain.Report;
import com.studentunion.report.domain.ReportRepository;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.ReviewCityAuthorization;

/** 审核写用例。按服务端授权表验证审核角色和城市，再按城市与报告标识查询对象。 */
@Service
@Transactional
public class ReportReviews {
    private final ReportRepository reports;
    private final Clock clock;
    private final ReviewCityAuthorization authorization;

    ReportReviews(ReportRepository reports, Clock clock, ReviewCityAuthorization authorization) {
        this.reports = reports;
        this.clock = clock;
        this.authorization = authorization;
    }

    /** 仅合规核验成功的待审记录可发布，同事务写入流水并发布 ReportApprovedEvent。 */
    public void approve(UUID reportId, CityCode authorizedCity, CurrentUser actor, boolean complianceVerified,
            boolean evidenceVerified) {
        Report report = requireReviewable(reportId, authorizedCity, actor);
        report.approve(reviewer(actor), complianceVerified, evidenceVerified, clock.instant());
        save(report);
    }

    /** 驳回待审记录，原因只用于作者反馈及审核流水。 */
    public void reject(UUID reportId, CityCode authorizedCity, CurrentUser actor, String reason) {
        Report report = requireReviewable(reportId, authorizedCity, actor);
        report.reject(reviewer(actor), reason, clock.instant());
        save(report);
    }

    /** 撤销既有核验，提交后所有公开读路径立即失去可见性。 */
    public void revokeCompliance(UUID reportId, CityCode authorizedCity, CurrentUser actor, String reason) {
        Report report = requireReviewable(reportId, authorizedCity, actor);
        report.revokeCompliance(reviewer(actor), reason, clock.instant());
        save(report);
    }

    private Report requireReviewable(UUID reportId, CityCode authorizedCity, CurrentUser actor) {
        if (!authorization.mayReview(actor, authorizedCity)) {
            throw new ForbiddenException("当前主体没有审核权限");
        }
        return reports.findByIdAndCityCode(reportId, authorizedCity)
                .orElseThrow(() -> new ResourceNotFoundException("审核范围内没有该报告"));
    }

    private static UUID reviewer(CurrentUser actor) {
        return UUID.fromString(Objects.requireNonNull(actor.principalId(), "审核人标识"));
    }

    private void save(Report report) {
        try {
            reports.save(report);
        } catch (OptimisticLockingFailureException conflict) {
            throw new ConflictException("报告已被其他审核员处理，请重新读取");
        }
    }
}
