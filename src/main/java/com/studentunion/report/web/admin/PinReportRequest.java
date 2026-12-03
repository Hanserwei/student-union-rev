package com.studentunion.report.web.admin;

import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** 缺少 pinned 应返回参数错误，避免隐式 false 撤销置顶。 */
record PinReportRequest(@NotNull Boolean pinned, @NotNull @PositiveOrZero Long expectedVersion, @Nullable String cityCode) {
}
