package com.studentunion.content.application.admin.view;

/** 通知条的投放范围筛选；指定城市代码时仅匹配该站点。 */
public enum NoticeScope {
    /** 包含全站及各城市。 */
    ALL,
    /** 仅全站公告。 */
    GLOBAL,
    /** 仅分城公告。 */
    CITY
}
