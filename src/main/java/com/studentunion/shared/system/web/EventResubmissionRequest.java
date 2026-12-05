package com.studentunion.shared.system.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 管理员发起单条重投时留存的操作原因。
 *
 * @param reason 管理员重投指定发布的审计原因，须非空白且最多 500 个字符
 */
record EventResubmissionRequest(@NotBlank @Size(min = 1, max = 500) String reason) {}
