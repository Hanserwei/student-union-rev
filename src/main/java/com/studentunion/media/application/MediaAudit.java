package com.studentunion.media.application;

import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.audit.AuditTarget;

/** 媒体操作的历史审计编码。每个动作绑定其目标类型，供写入和台账筛选共用。 */
public final class MediaAudit {
    public static final String MODULE = "media";

    public static final AuditTarget PUBLIC_MEDIA = new AuditTarget(MODULE, "PUBLIC_MEDIA");
    public static final AuditAction PUBLIC_MEDIA_UPLOADED = PUBLIC_MEDIA.action("PUBLIC_MEDIA_UPLOADED");

    public static final AuditTarget PRIVATE_REVIEW_EVIDENCE = new AuditTarget(MODULE, "PRIVATE_REVIEW_EVIDENCE");
    public static final AuditAction MEDIA_MAINTENANCE_PURGE = PRIVATE_REVIEW_EVIDENCE.action("MEDIA_MAINTENANCE_PURGE");

    public static final AuditTarget MEDIA_PROCESSING_JOB = new AuditTarget(MODULE, "MEDIA_PROCESSING_JOB");
    public static final AuditAction MEDIA_JOB_RETRIED = MEDIA_PROCESSING_JOB.action("MEDIA_JOB_RETRIED");

    private MediaAudit() {}
}
