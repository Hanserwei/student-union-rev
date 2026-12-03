package com.studentunion.report.application.admin;

/** 置顶操作完成后的公开排序标记与下一次操作所需的聚合版本。 */
public record ReportPinResult(boolean pinned, long version) {
}
