package com.studentunion.catalog;

/** 面向浏览端的档案业务可用状态，休息中的已审核档案仍可检索。 */
public enum AvailabilityStatus {
    /** 当前开放。 */
    OPEN,
    /** 暂时休息。 */
    RESTING,
    /** 当前状态尚未确认，不应显示为营业或休息。 */
    UNKNOWN
}
