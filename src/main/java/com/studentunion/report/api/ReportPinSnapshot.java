package com.studentunion.report.api;

/**
 * 管理员调整报告公开排序后的保存回执。
 *
 * @param pinned 保存后报告的实际置顶标记
 * @param version 保存后的报告版本，用于下一次条件写入
 */
public record ReportPinSnapshot(boolean pinned, long version) {}
