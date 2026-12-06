package com.studentunion.content.web.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** 精选位置和已读版本均须显式指定，避免缺省布尔值意外取消推荐。 */
record EntertainmentFeatureRequest(@NotNull Boolean featured, @NotNull @PositiveOrZero Long expectedVersion) {}
