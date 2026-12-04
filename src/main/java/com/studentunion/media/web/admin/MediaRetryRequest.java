package com.studentunion.media.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 运维人员重置失败任务的审计原因。 */
record MediaRetryRequest(@NotBlank @Size(min = 1, max = 500) String reason) {}
