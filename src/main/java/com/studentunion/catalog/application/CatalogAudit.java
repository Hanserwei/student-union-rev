package com.studentunion.catalog.application;

import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.audit.AuditTarget;

/** 车库操作的历史审计编码。每个动作绑定其目标类型，供写入和台账筛选共用。 */
public final class CatalogAudit {
    public static final String MODULE = "catalog";

    public static final AuditTarget LISTING = new AuditTarget(MODULE, "LISTING");
    public static final AuditAction LISTING_CREATED = LISTING.action("LISTING_CREATED");
    public static final AuditAction LISTING_UPDATED = LISTING.action("LISTING_UPDATED");
    public static final AuditAction LISTING_DELETED = LISTING.action("LISTING_DELETED");
    public static final AuditAction LISTING_AVAILABILITY_CHANGED = LISTING.action("LISTING_AVAILABILITY_CHANGED");
    public static final AuditAction LISTING_RENAMED = LISTING.action("LISTING_RENAMED");
    public static final AuditAction LISTING_ALIAS_ADDED = LISTING.action("LISTING_ALIAS_ADDED");
    public static final AuditAction LISTING_ALIAS_REMOVED = LISTING.action("LISTING_ALIAS_REMOVED");
    public static final AuditAction LISTING_PUBLISHED = LISTING.action("LISTING_PUBLISHED");
    public static final AuditAction LISTING_UNPUBLISHED = LISTING.action("LISTING_UNPUBLISHED");
    public static final AuditAction LISTING_COMPLIANCE_VERIFIED = LISTING.action("LISTING_COMPLIANCE_VERIFIED");
    public static final AuditAction LISTING_COMPLIANCE_REVOKED = LISTING.action("LISTING_COMPLIANCE_REVOKED");
    public static final AuditAction LISTING_REAL_SHOT_ADDED = LISTING.action("LISTING_REAL_SHOT_ADDED");
    public static final AuditAction LISTING_REAL_SHOT_REMOVED = LISTING.action("LISTING_REAL_SHOT_REMOVED");
    public static final AuditAction LISTING_REAL_SHOTS_REMOVED = LISTING.action("LISTING_REAL_SHOTS_REMOVED");
    public static final AuditAction LISTING_REAL_SHOTS_REORDERED = LISTING.action("LISTING_REAL_SHOTS_REORDERED");
    public static final AuditAction LISTING_REAL_SHOT_PREVIEWED = LISTING.action("LISTING_REAL_SHOT_PREVIEWED");
    public static final AuditAction LISTING_REAL_SHOT_PREVIEW_DENIED = LISTING
            .action("LISTING_REAL_SHOT_PREVIEW_DENIED");

    public static final AuditTarget COLLECTION = new AuditTarget(MODULE, "COLLECTION");
    public static final AuditAction COLLECTION_CREATED = COLLECTION.action("COLLECTION_CREATED");
    public static final AuditAction COLLECTION_UPDATED = COLLECTION.action("COLLECTION_UPDATED");
    public static final AuditAction COLLECTION_PUBLISHED = COLLECTION.action("COLLECTION_PUBLISHED");
    public static final AuditAction COLLECTION_UNPUBLISHED = COLLECTION.action("COLLECTION_UNPUBLISHED");
    public static final AuditAction COLLECTION_DELETED = COLLECTION.action("COLLECTION_DELETED");
    public static final AuditAction COLLECTIONS_REORDERED = COLLECTION.action("COLLECTIONS_REORDERED");

    public static final AuditTarget TAG_GROUP = new AuditTarget(MODULE, "TAG_GROUP");
    public static final AuditAction TAG_GROUP_CREATED = TAG_GROUP.action("TAG_GROUP_CREATED");
    public static final AuditAction TAG_GROUP_UPDATED = TAG_GROUP.action("TAG_GROUP_UPDATED");
    public static final AuditAction TAG_GROUP_DELETED = TAG_GROUP.action("TAG_GROUP_DELETED");
    public static final AuditAction TAG_GROUPS_REORDERED = TAG_GROUP.action("TAG_GROUPS_REORDERED");
    public static final AuditAction TAGS_REORDERED = TAG_GROUP.action("TAGS_REORDERED");

    public static final AuditTarget TAG = new AuditTarget(MODULE, "TAG");
    public static final AuditAction TAG_CREATED = TAG.action("TAG_CREATED");
    public static final AuditAction TAG_UPDATED = TAG.action("TAG_UPDATED");
    public static final AuditAction TAG_STATUS_CHANGED = TAG.action("TAG_STATUS_CHANGED");
    public static final AuditAction TAG_DELETED = TAG.action("TAG_DELETED");

    private CatalogAudit() {}
}
