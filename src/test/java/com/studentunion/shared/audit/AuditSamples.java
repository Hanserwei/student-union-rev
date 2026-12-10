package com.studentunion.shared.audit;

/** 独立于业务模块的审计样本，用于验证追加、查询与分面排序。 */
final class AuditSamples {
    static final AuditAction ENTRY_UPDATED = new AuditTarget("directory", "ENTRY").action("ENTRY_UPDATED");
    static final AuditAction ITEM_DELETED = new AuditTarget("inventory", "ITEM").action("ITEM_DELETED");

    private AuditSamples() {}
}
