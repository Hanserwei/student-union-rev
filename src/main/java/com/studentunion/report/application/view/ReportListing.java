package com.studentunion.report.application.view;

import org.jspecify.annotations.Nullable;

/**
 * 报告详情所需的已发布档案导航信息。
 *
 * @param cityCode 报告及关联档案的归属城市代码
 * @param displayCode 关联档案当前的公开展示编号，在所属城市内定位
 * @param stageName 关联档案对外使用的花名
 * @param coverThumbnailUrl 关联档案可公开的封面预览地址，没有合适的公开媒体时为空
 */
public record ReportListing(
        String cityCode,
        String displayCode,
        String stageName,
        @Nullable String coverThumbnailUrl) {
}
