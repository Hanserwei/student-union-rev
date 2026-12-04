package com.studentunion.shared.system.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 管理员发起单条重投时留存的操作原因。 */
record EventResubmissionRequest(@NotBlank @Size(min = 1, max = 500) String reason) {}
