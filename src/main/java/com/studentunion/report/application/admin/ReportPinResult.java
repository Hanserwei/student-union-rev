package com.studentunion.report.application.admin;

/**
 * 置顶操作完成后的公开排序标记与下一次操作所需的聚合版本。
 *
 * @param pinned 写入完成后报告实际的置顶标记
 * @param version 置顶操作保存后的聚合版本，供下一次条件写入使用
 */
public record ReportPinResult(boolean pinned, long version) {
}
