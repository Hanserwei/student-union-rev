package com.studentunion.catalog.application.admin.tag;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/** 分组的完整运营属性。 */
public record TagGroupFields(@NotBlank String code, @NotBlank String name, boolean multiSelect,
        @PositiveOrZero int sortOrder, boolean enabled, @Nullable Long expectedVersion) {}
