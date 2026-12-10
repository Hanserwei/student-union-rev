package com.studentunion.content.application;

import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.audit.AuditTarget;

/** 内容操作的历史审计编码。每个动作绑定其目标类型，供写入和台账筛选共用。 */
public final class ContentAudit {
    public static final String MODULE = "content";

    public static final AuditTarget NOTICE = new AuditTarget(MODULE, "NOTICE");
    public static final AuditAction NOTICE_CREATED = NOTICE.action("NOTICE_CREATED");
    public static final AuditAction NOTICE_UPDATED = NOTICE.action("NOTICE_UPDATED");
    public static final AuditAction NOTICE_STATUS_CHANGED = NOTICE.action("NOTICE_STATUS_CHANGED");
    public static final AuditAction NOTICE_DELETED = NOTICE.action("NOTICE_DELETED");
    public static final AuditAction NOTICES_REORDERED = NOTICE.action("NOTICES_REORDERED");

    public static final AuditTarget FAQ = new AuditTarget(MODULE, "FAQ");
    public static final AuditAction FAQ_CREATED = FAQ.action("FAQ_CREATED");
    public static final AuditAction FAQ_UPDATED = FAQ.action("FAQ_UPDATED");
    public static final AuditAction FAQ_PUBLISHED = FAQ.action("FAQ_PUBLISHED");
    public static final AuditAction FAQ_UNPUBLISHED = FAQ.action("FAQ_UNPUBLISHED");
    public static final AuditAction FAQ_DELETED = FAQ.action("FAQ_DELETED");
    public static final AuditAction FAQS_REORDERED = FAQ.action("FAQS_REORDERED");

    public static final AuditTarget ENTERTAINMENT = new AuditTarget(MODULE, "ENTERTAINMENT");
    public static final AuditAction ENTERTAINMENT_CREATED = ENTERTAINMENT.action("ENTERTAINMENT_CREATED");
    public static final AuditAction ENTERTAINMENT_UPDATED = ENTERTAINMENT.action("ENTERTAINMENT_UPDATED");
    public static final AuditAction ENTERTAINMENT_FEATURED = ENTERTAINMENT.action("ENTERTAINMENT_FEATURED");
    public static final AuditAction ENTERTAINMENT_UNFEATURED = ENTERTAINMENT.action("ENTERTAINMENT_UNFEATURED");
    public static final AuditAction ENTERTAINMENT_PUBLISHED = ENTERTAINMENT.action("ENTERTAINMENT_PUBLISHED");
    public static final AuditAction ENTERTAINMENT_UNPUBLISHED = ENTERTAINMENT.action("ENTERTAINMENT_UNPUBLISHED");
    public static final AuditAction ENTERTAINMENT_DELETED = ENTERTAINMENT.action("ENTERTAINMENT_DELETED");

    public static final AuditTarget ANNOUNCEMENT = new AuditTarget(MODULE, "ANNOUNCEMENT");
    public static final AuditAction ANNOUNCEMENT_CREATED = ANNOUNCEMENT.action("ANNOUNCEMENT_CREATED");
    public static final AuditAction ANNOUNCEMENT_UPDATED = ANNOUNCEMENT.action("ANNOUNCEMENT_UPDATED");
    public static final AuditAction ANNOUNCEMENT_PUBLISHED = ANNOUNCEMENT.action("ANNOUNCEMENT_PUBLISHED");
    public static final AuditAction ANNOUNCEMENT_UNPUBLISHED = ANNOUNCEMENT.action("ANNOUNCEMENT_UNPUBLISHED");
    public static final AuditAction ANNOUNCEMENT_REPINNED = ANNOUNCEMENT.action("ANNOUNCEMENT_REPINNED");
    public static final AuditAction ANNOUNCEMENT_DELETED = ANNOUNCEMENT.action("ANNOUNCEMENT_DELETED");
    public static final AuditAction ANNOUNCEMENTS_PIN_ORDER_UPDATED = ANNOUNCEMENT
            .action("ANNOUNCEMENTS_PIN_ORDER_UPDATED");

    private ContentAudit() {}
}
