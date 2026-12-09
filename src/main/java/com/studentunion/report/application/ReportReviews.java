package com.studentunion.report.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.media.ReviewEvidencePort;
import com.studentunion.report.domain.Report;
import com.studentunion.report.domain.ReportRepository;
import com.studentunion.report.domain.review.ReportReviewEvent;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.ReviewCityAuthorizer;

/** 审核写用例。按服务端授权表验证审核角色和城市，再按城市与报告标识查询对象。 */
@Service
@Transactional
public class ReportReviews {
    private final ReportRepository reports;
    private final Clock clock;
    private final ReviewCityAuthorizer authorization;

    private final ReviewEvidencePort evidence;
    private final AdminAuditRecorder audit;

    ReportReviews(ReportRepository reports, Clock clock, ReviewCityAuthorizer authorization,
            ReviewEvidencePort evidence, AdminAuditRecorder audit) {
        this.audit = audit;
        this.evidence = evidence;
        this.reports = reports;
        this.clock = clock;
        this.authorization = authorization;
    }

    /**
     * 对工作台读取的报告版本确认合规，保存审核流水并发布奖励事实。未指定核验时间时取当前 UTC 时间。
     * @throws ConflictException 版本过时、状态不允许通过、合规确认不完整或缺少可核验凭证
     */
    public void approve(UUID reportId, CityCode authorizedCity, CurrentUser actor, boolean complianceVerified,
            boolean evidenceVerified, boolean authorizedMediaBonus, @Nullable Instant verifiedAt, @Nullable String label,
            long expectedVersion) {
        Report report = requireReviewable(reportId, authorizedCity, actor, expectedVersion);
        if (evidenceVerified && evidence.listReportEvidencesForReviewer(reportId, actor, authorizedCity).stream()
                .noneMatch(item -> item.processingStatus().equals("READY"))) {
            throw new ConflictException("没有处理完成且在保留期内的核验凭证");
        }
        Instant now = clock.instant();
        ReportReviewEvent event = report.approve(reviewer(actor), complianceVerified, evidenceVerified, authorizedMediaBonus,
                verifiedAt == null ? now : verifiedAt, label, now);
        saveDecision(report, actor, event, "REPORT_APPROVED");
    }

    /**
     * 在指定版本的待审报告上记录驳回决定，原因仅供作者及获授权的审核人员读取。
     * @return 仓储保存驳回决定后的聚合版本
     * @throws ConflictException 版本过时或报告已离开待审状态
     */
    public long reject(UUID reportId, CityCode authorizedCity, CurrentUser actor, String reason, long expectedVersion) {
        Report report = requireReviewable(reportId, authorizedCity, actor, expectedVersion);
        ReportReviewEvent event = report.reject(reviewer(actor), reason, clock.instant());
        return saveDecision(report, actor, event, "REPORT_REJECTED");
    }

    /**
     * 撤销指定版本报告的合规结论，提交后使所有公开读路径立即失去可见性。
     * @throws ConflictException 版本过时或报告没有有效的合规结论
     */
    public void revokeCompliance(UUID reportId, CityCode authorizedCity, CurrentUser actor, String reason,
            long expectedVersion) {
        Report report = requireReviewable(reportId, authorizedCity, actor, expectedVersion);
        ReportReviewEvent event = report.revokeCompliance(reviewer(actor), reason, clock.instant());
        saveDecision(report, actor, event, "REPORT_COMPLIANCE_REVOKED");
    }

    private Report requireReviewable(UUID reportId, CityCode authorizedCity, CurrentUser actor, long expectedVersion) {
        authorization.requireReview(actor, authorizedCity);
        Report report = reports.findByIdAndCityCode(reportId, authorizedCity)
                .orElseThrow(() -> new ResourceNotFoundException("审核范围内没有该报告"));
        AggregateVersions.require(report, expectedVersion);
        return report;
    }

    private static UUID reviewer(CurrentUser actor) {
        return UUID.fromString(Objects.requireNonNull(actor.principalId(), "审核人标识"));
    }

    /** 审核决策事件由仓储同步发布，使用 eventId 将两本流水关联；任一写入失败会一起回滚。 */
    private long saveDecision(Report report, CurrentUser actor, ReportReviewEvent event, String action) {
        Report saved;
        try {
            saved = reports.save(report);
        } catch (OptimisticLockingFailureException conflict) {
            throw new ConflictException("报告已被其他审核员处理，请重新读取");
        }
        audit.record(actor, "report", action, "REPORT", report.id().toString(), report.cityCode(), event.reason(),
                Map.of("eventId", event.id(), "complianceVerified", event.complianceVerified(),
                        "evidenceVerified", event.evidenceVerified(), "authorizedMediaBonus", event.authorizedMediaBonus()));
        return Objects.requireNonNull(saved.version());
    }
}
