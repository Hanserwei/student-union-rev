package com.studentunion.identity.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 必须基于当前会员版本执行的治理操作。
 *
 * @param reason 此次治理操作针对的非负账号版本，客户端读取后原样回传
 * @param expectedVersion 本次账号变更的审计原因，必填、非空白，最多 500 个字符
 */
record VersionedGovernanceReason(@NotBlank @Size(max = 500) String reason,
        @NotNull @PositiveOrZero Long expectedVersion) {}
