package com.studentunion.region.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/** 行政区编码在路径所属城市内唯一。 */
record DistrictCreation(@NotBlank String code, @NotBlank String name, boolean enabled, @PositiveOrZero int sortOrder,
        @Nullable Long expectedVersion) {
}
