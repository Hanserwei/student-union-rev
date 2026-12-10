package com.studentunion.shared.system;

import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.audit.AuditTarget;

/** 事件运维操作的历史审计编码。每个动作绑定其目标类型，供写入和台账筛选共用。 */
public final class SystemAudit {
    public static final String MODULE = "system";

    public static final AuditTarget EVENT_PUBLICATION = new AuditTarget(MODULE, "EVENT_PUBLICATION");
    public static final AuditAction MODULITH_EVENT_RESUBMITTED = EVENT_PUBLICATION.action("MODULITH_EVENT_RESUBMITTED");
    public static final AuditAction MODULITH_FAILED_EVENTS_RESUBMITTED = EVENT_PUBLICATION
            .action("MODULITH_FAILED_EVENTS_RESUBMITTED");

    private SystemAudit() {}
}
