package com.studentunion.shared.system.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * 发布时间至少达到指定秒数的失败记录才能进入本批，缺省秒数为零。
 *
 * @param olderThanSeconds 按原始发布时间计算的最小年龄，单位为秒，范围 0–86400，为空时按零处理
 * @param reason 批量重投失败发布的审计原因，须非空白且最多 500 个字符
 */
record FailedResubmissionRequest(
        @Schema(defaultValue = "0") @Min(0) @Max(86400) @Nullable Integer olderThanSeconds,
        @NotBlank @Size(min = 1, max = 500) String reason) {}
