package com.studentunion.region.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** 行政区配置修订保留编码和城市归属。 */
record DistrictRevision(@NotBlank String name, boolean enabled, @PositiveOrZero int sortOrder,
        @NotNull @PositiveOrZero Long expectedVersion) {
}
