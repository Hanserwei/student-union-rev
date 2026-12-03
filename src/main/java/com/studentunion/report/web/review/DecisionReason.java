package com.studentunion.report.web.review;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/** 驳回或撤销需要可追溯的说明。 */
record DecisionReason(@NotBlank @Size(max = 1000) String reason, @PositiveOrZero @Nullable Long expectedVersion) {}
