package com.studentunion.identity.application;

import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.audit.AuditTarget;

/** 账号操作的历史审计编码。每个动作绑定其目标类型，供写入和台账筛选共用。 */
public final class IdentityAudit {
    public static final String MODULE = "identity";

    public static final AuditTarget USER_ACCOUNT = new AuditTarget(MODULE, "USER_ACCOUNT");
    public static final AuditAction USER_SUSPENDED = USER_ACCOUNT.action("USER_SUSPENDED");
    public static final AuditAction USER_ACTIVATED = USER_ACCOUNT.action("USER_ACTIVATED");
    public static final AuditAction USER_SESSIONS_REVOKED = USER_ACCOUNT.action("USER_SESSIONS_REVOKED");
    public static final AuditAction USER_ROLES_REPLACED = USER_ACCOUNT.action("USER_ROLES_REPLACED");
    public static final AuditAction REVIEW_CITIES_REPLACED = USER_ACCOUNT.action("REVIEW_CITIES_REPLACED");
    public static final AuditAction TELEGRAM_UNBOUND = USER_ACCOUNT.action("TELEGRAM_UNBOUND");
    public static final AuditAction USER_PASSWORD_RESET = USER_ACCOUNT.action("USER_PASSWORD_RESET");

    private IdentityAudit() {}
}
