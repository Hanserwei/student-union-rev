package com.studentunion.incentive.web.admin.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** 四级徽章的可编辑资料；编码和级别由服务端固定。 */
public record BadgeSettingsRequest(@NotBlank String name, @NotBlank String description,
        @NotNull @PositiveOrZero Long requiredReputation, @NotBlank String iconKey, @NotNull Boolean enabled,
        @NotNull @PositiveOrZero Long expectedVersion) {}
