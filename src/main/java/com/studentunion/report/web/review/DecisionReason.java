package com.studentunion.report.web.review;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 驳回或撤销需要可追溯的说明。 */
record DecisionReason(@NotBlank @Size(max = 1000) String reason, @NotNull @PositiveOrZero Long expectedVersion) {}
