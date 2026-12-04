package com.studentunion.shared.system.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** 发布时间至少达到指定秒数的失败记录才能进入本批，缺省秒数为零。 */
record FailedResubmissionRequest(@Schema(defaultValue = "0") @Min(0) @Max(86400) @Nullable Integer olderThanSeconds,
        @NotBlank @Size(min = 1, max = 500) String reason) {}
