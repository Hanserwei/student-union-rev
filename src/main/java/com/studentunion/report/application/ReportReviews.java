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

    /** 仅合规核验成功的待审记录可发布，同事务写入流水并发布 ReportApprovedEvent。 */
    public void approve(UUID reportId, CityCode authorizedCity, CurrentUser actor, boolean complianceVerified,
            boolean evidenceVerified) {
        approve(reportId, authorizedCity, actor, complianceVerified, evidenceVerified, false);
    }

    /** 在报告审批事务内记录媒体授权判定并发出奖励事实。 */
    public void approve(UUID reportId, CityCode authorizedCity, CurrentUser actor, boolean complianceVerified,
            boolean evidenceVerified, boolean authorizedMediaBonus) {
        approve(reportId, authorizedCity, actor, complianceVerified, evidenceVerified, authorizedMediaBonus, null, null);
    }

    /** 核验时间缺省采用服务端时钟，公开署名与后台账号隔离。 */
    public void approve(UUID reportId, CityCode authorizedCity, CurrentUser actor, boolean complianceVerified,
            boolean evidenceVerified, boolean authorizedMediaBonus, @Nullable Instant verifiedAt, @Nullable String label) {
        approve(reportId, authorizedCity, actor, complianceVerified, evidenceVerified, authorizedMediaBonus, verifiedAt, label, null);
    }

    /** 比较工作台读取的版本后作出最终核验；旧版请求沿用加载版本的仓储乐观锁。 */
    public void approve(UUID reportId, CityCode authorizedCity, CurrentUser actor, boolean complianceVerified,
            boolean evidenceVerified, boolean authorizedMediaBonus, @Nullable Instant verifiedAt, @Nullable String label,
            @Nullable Long expectedVersion) {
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

    /** 驳回待审记录，原因只用于作者反馈及审核流水。 */
    public void reject(UUID reportId, CityCode authorizedCity, CurrentUser actor, String reason) {
        reject(reportId, authorizedCity, actor, reason, null);
    }

    /** 核对指定版本并驱动驳回，同步记录两本操作流水。 */
    public void reject(UUID reportId, CityCode authorizedCity, CurrentUser actor, String reason, @Nullable Long expectedVersion) {
        Report report = requireReviewable(reportId, authorizedCity, actor, expectedVersion);
        ReportReviewEvent event = report.reject(reviewer(actor), reason, clock.instant());
        saveDecision(report, actor, event, "REPORT_REJECTED");
    }

    /** 撤销既有核验，提交后所有公开读路径立即失去可见性。 */
    public void revokeCompliance(UUID reportId, CityCode authorizedCity, CurrentUser actor, String reason) {
        revokeCompliance(reportId, authorizedCity, actor, reason, null);
    }

    /** 比较工作台版本后撤销合规，使操作说明与实际撤销的报告一致。 */
    public void revokeCompliance(UUID reportId, CityCode authorizedCity, CurrentUser actor, String reason,
            @Nullable Long expectedVersion) {
        Report report = requireReviewable(reportId, authorizedCity, actor, expectedVersion);
        ReportReviewEvent event = report.revokeCompliance(reviewer(actor), reason, clock.instant());
        saveDecision(report, actor, event, "REPORT_COMPLIANCE_REVOKED");
    }

    private Report requireReviewable(UUID reportId, CityCode authorizedCity, CurrentUser actor, @Nullable Long expectedVersion) {
        authorization.requireReview(actor, authorizedCity);
        Report report = reports.findByIdAndCityCode(reportId, authorizedCity)
                .orElseThrow(() -> new ResourceNotFoundException("审核范围内没有该报告"));
        // 兼容上线前的审核客户端；所有请求在 save 时均会校验本事务加载的版本。
        if (expectedVersion != null) {
            AggregateVersions.require(report, expectedVersion);
        }
        return report;
    }

    private static UUID reviewer(CurrentUser actor) {
        return UUID.fromString(Objects.requireNonNull(actor.principalId(), "审核人标识"));
    }

    /** 审核决策事件由仓储同步发布，使用 eventId 将两本流水关联；任一写入失败会一起回滚。 */
    private void saveDecision(Report report, CurrentUser actor, ReportReviewEvent event, String action) {
        try {
            reports.save(report);
        } catch (OptimisticLockingFailureException conflict) {
            throw new ConflictException("报告已被其他审核员处理，请重新读取");
        }
        audit.record(actor, "report", action, "REPORT", report.id().toString(), report.cityCode(), event.reason(),
                Map.of("eventId", event.id(), "complianceVerified", event.complianceVerified(),
                        "evidenceVerified", event.evidenceVerified(), "authorizedMediaBonus", event.authorizedMediaBonus()));
    }
}
