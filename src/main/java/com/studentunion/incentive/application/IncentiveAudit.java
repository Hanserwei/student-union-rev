package com.studentunion.incentive.application;

import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.audit.AuditTarget;

/** 激励操作的历史审计编码。每个动作绑定其目标类型，供写入和台账筛选共用。 */
public final class IncentiveAudit {
    public static final String MODULE = "incentive";

    public static final AuditTarget ACTIVITY = new AuditTarget(MODULE, "ACTIVITY");
    public static final AuditAction ACTIVITY_CREATED = ACTIVITY.action("ACTIVITY_CREATED");
    public static final AuditAction ACTIVITY_UPDATED = ACTIVITY.action("ACTIVITY_UPDATED");
    public static final AuditAction ACTIVITY_PUBLISHED = ACTIVITY.action("ACTIVITY_PUBLISHED");
    public static final AuditAction ACTIVITY_ARCHIVED = ACTIVITY.action("ACTIVITY_ARCHIVED");
    public static final AuditAction ACTIVITY_DELETED = ACTIVITY.action("ACTIVITY_DELETED");
    public static final AuditAction ACTIVITIES_REORDERED = ACTIVITY.action("ACTIVITIES_REORDERED");

    public static final AuditTarget TASK = new AuditTarget(MODULE, "TASK");
    public static final AuditAction TASK_CREATED = TASK.action("TASK_CREATED");
    public static final AuditAction TASK_UPDATED = TASK.action("TASK_UPDATED");
    public static final AuditAction TASK_ENABLED = TASK.action("TASK_ENABLED");
    public static final AuditAction TASK_DISABLED = TASK.action("TASK_DISABLED");
    public static final AuditAction TASK_DELETED = TASK.action("TASK_DELETED");
    public static final AuditAction TASKS_REORDERED = TASK.action("TASKS_REORDERED");

    public static final AuditTarget BADGE = new AuditTarget(MODULE, "BADGE");
    public static final AuditAction BADGE_UPDATED = BADGE.action("BADGE_UPDATED");

    public static final AuditTarget INCENTIVE_ACCOUNT = new AuditTarget(MODULE, "INCENTIVE_ACCOUNT");
    public static final AuditAction ADJUST = INCENTIVE_ACCOUNT.action("ADJUST");

    public static final AuditTarget SPEECH_RANKING = new AuditTarget(MODULE, "SPEECH_RANKING");
    public static final AuditAction RANKING_SETTLED = SPEECH_RANKING.action("RANKING_SETTLED");

    private IncentiveAudit() {}
}
