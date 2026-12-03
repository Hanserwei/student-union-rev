package com.studentunion.catalog.application.admin.tag;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/** 标签的编辑输入，所有对外文案统一通过成年语义守卫。 */
public record TagFields(@NotNull UUID groupId, @NotBlank String code, @NotBlank String name,
        @NotNull String description, @Nullable String supportNote, boolean quickFilter,
        @PositiveOrZero int sortOrder, boolean enabled, @Nullable Long expectedVersion) {}
