package com.studentunion.region.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/** 管理员显式指定新建站点编码和初始启用态。 */
record CityCreation(@NotBlank String code, @NotBlank String name, @NotBlank String siteDomain,
        @Nullable String supportContactUrl, boolean enabled, @PositiveOrZero int sortOrder,
        @Nullable Long expectedVersion) {
}
