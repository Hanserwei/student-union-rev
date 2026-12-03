package com.studentunion.report.application.view;

import org.jspecify.annotations.Nullable;

/** 报告详情所需的已发布档案导航信息。 */
public record ReportListing(String cityCode, String displayCode, String stageName, @Nullable String coverThumbnailUrl) {
}
