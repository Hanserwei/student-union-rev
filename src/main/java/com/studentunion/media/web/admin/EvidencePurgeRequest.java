package com.studentunion.media.web.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * 每类队列独立使用 limit 配额，省略开关时同时清理孤立上传。
 *
 * @param limit 每个销毁队列独立的处理上限，范围 1–200，为空时取 50
 * @param includeOrphans 是否同时处理超时未认领凭证，为空时取 true
 * @param reason 手工销毁操作的审计原因，须非空白且最多 500 个字符
 */
record EvidencePurgeRequest(
        @Schema(defaultValue = "50") @Min(1) @Max(200) @Nullable Integer limit,
        @Schema(defaultValue = "true") @Nullable Boolean includeOrphans,
        @NotBlank @Size(min = 1, max = 500) String reason) {}
