package com.studentunion.region.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/** 修改站点资料时携带读取到的版本。 */
record CityRevision(@NotBlank String name, @NotBlank String siteDomain, @Nullable String supportContactUrl,
        @PositiveOrZero int sortOrder, @NotNull @PositiveOrZero Long expectedVersion) {
}
