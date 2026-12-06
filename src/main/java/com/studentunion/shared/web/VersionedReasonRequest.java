package com.studentunion.shared.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 管理员对已读版本执行治理操作，审计理由随 JSON 正文提交。
 * @param expectedVersion 管理投影返回的非负版本
 * @param reason 可供日后复核的操作理由，最多 500 字
 */
public record VersionedReasonRequest(@NotNull @PositiveOrZero Long expectedVersion,
        @NotBlank @Size(min = 1, max = 500) String reason) {}
