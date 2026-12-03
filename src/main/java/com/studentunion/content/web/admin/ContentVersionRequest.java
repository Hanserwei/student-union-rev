package com.studentunion.content.web.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/** 稿件状态变更以其稳定标识定位；显式城市可进一步核对范围。 */
record ContentVersionRequest(@NotNull @PositiveOrZero Long expectedVersion, @Nullable String cityCode) {
}
