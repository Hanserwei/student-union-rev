package com.studentunion.media.web.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** 每类队列独立使用 limit 配额，省略开关时同时清理孤立上传。 */
record EvidencePurgeRequest(@Schema(defaultValue = "50") @Min(1) @Max(200) @Nullable Integer limit,
        @Schema(defaultValue = "true") @Nullable Boolean includeOrphans, @NotBlank @Size(min = 1, max = 500) String reason) {}
