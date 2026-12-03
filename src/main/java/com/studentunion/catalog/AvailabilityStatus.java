package com.studentunion.catalog;

/** 面向浏览端的档案业务可用状态，休息中的已审核档案仍可检索。 */
public enum AvailabilityStatus {
    /** 当前开放。 */
    OPEN,
    /** 暂时休息。 */
    RESTING
}
