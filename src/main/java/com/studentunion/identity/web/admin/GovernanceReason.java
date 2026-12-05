package com.studentunion.identity.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 需要在审计中说明治理原因的操作。
 *
 * @param reason 本次账号治理操作的审计原因，必填、非空白，最多 500 个字符
 */
record GovernanceReason(@NotBlank @Size(max = 500) String reason) {}
