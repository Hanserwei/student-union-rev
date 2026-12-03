package com.studentunion.identity.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 必须基于当前会员版本执行的治理操作。 */
record VersionedGovernanceReason(@NotBlank @Size(max = 500) String reason,
        @NotNull @PositiveOrZero Long expectedVersion) {}
