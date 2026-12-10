package com.studentunion.report.application.admin;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.report.application.ReportAudit;
import com.studentunion.report.domain.Report;
import com.studentunion.report.domain.ReportRepository;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;

/** 管理员对指定报告的运营事务。审计城市取自目标本身，所选站点不影响操作。 */
@Service
@Transactional
public class ReportPinService {
    private final ReportRepository reports;
    private final AdminAuditRecorder audit;

    ReportPinService(ReportRepository reports, AdminAuditRecorder audit) {
        this.reports = reports;
        this.audit = audit;
    }

    /**
     * 核对已读版本、调整公开报告置顶并记录审计。
     * @throws ForbiddenException 当前主体没有管理员角色
     * @throws com.studentunion.shared.error.ConflictException 版本过时或报告已经失去公开资格
     */
    public ReportPinResult pin(UUID id, boolean pinned, long expectedVersion, @Nullable String cityCode,
            CurrentUser actor) {
        if (!actor.hasRole(ActorRole.ADMIN)) {
            throw new ForbiddenException("报告置顶仅允许管理员操作");
        }
        Report report = reports.findById(id).orElseThrow(() -> new ResourceNotFoundException("报告不存在"));
        if (cityCode != null && !new CityCode(cityCode).equals(report.cityCode())) {
            throw new ResourceNotFoundException("指定城市没有该报告");
        }
        AggregateVersions.require(report, expectedVersion);
        report.pin(pinned);
        Report saved = reports.save(report);
        long version = Objects.requireNonNull(saved.version());
        audit.record(actor, ReportAudit.REPORT_PIN_CHANGED, id.toString(), saved.cityCode(), null,
                Map.of("pinned", pinned, "version", version));
        return new ReportPinResult(pinned, version);
    }
}
