package com.studentunion.report.application;

import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.audit.AuditTarget;

/** 报告操作的历史审计编码。每个动作绑定其目标类型，供写入和台账筛选共用。 */
public final class ReportAudit {
    public static final String MODULE = "report";

    public static final AuditTarget REPORT = new AuditTarget(MODULE, "REPORT");
    public static final AuditAction REPORT_APPROVED = REPORT.action("REPORT_APPROVED");
    public static final AuditAction REPORT_REJECTED = REPORT.action("REPORT_REJECTED");
    public static final AuditAction REPORT_COMPLIANCE_REVOKED = REPORT.action("REPORT_COMPLIANCE_REVOKED");
    public static final AuditAction REPORT_PIN_CHANGED = REPORT.action("REPORT_PIN_CHANGED");

    private ReportAudit() {}
}
