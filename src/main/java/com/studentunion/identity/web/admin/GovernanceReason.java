package com.studentunion.identity.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 需要在审计中说明治理原因的操作。 */
record GovernanceReason(@NotBlank @Size(max = 500) String reason) {}
