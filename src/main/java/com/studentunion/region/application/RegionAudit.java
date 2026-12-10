package com.studentunion.region.application;

import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.audit.AuditTarget;

/** 地区操作的历史审计编码。每个动作绑定其目标类型，供写入和台账筛选共用。 */
public final class RegionAudit {
    public static final String MODULE = "region";

    public static final AuditTarget CITY = new AuditTarget(MODULE, "CITY");
    public static final AuditAction CITY_CREATED = CITY.action("CITY_CREATED");
    public static final AuditAction CITY_UPDATED = CITY.action("CITY_UPDATED");
    public static final AuditAction CITY_STATUS_CHANGED = CITY.action("CITY_STATUS_CHANGED");
    public static final AuditAction CITY_DELETED = CITY.action("CITY_DELETED");
    public static final AuditAction CITIES_REORDERED = CITY.action("CITIES_REORDERED");

    public static final AuditTarget DISTRICT = new AuditTarget(MODULE, "DISTRICT");
    public static final AuditAction DISTRICT_CREATED = DISTRICT.action("DISTRICT_CREATED");
    public static final AuditAction DISTRICT_UPDATED = DISTRICT.action("DISTRICT_UPDATED");
    public static final AuditAction DISTRICT_STATUS_CHANGED = DISTRICT.action("DISTRICT_STATUS_CHANGED");
    public static final AuditAction DISTRICT_DELETED = DISTRICT.action("DISTRICT_DELETED");
    public static final AuditAction DISTRICTS_REORDERED = DISTRICT.action("DISTRICTS_REORDERED");

    private RegionAudit() {}
}
