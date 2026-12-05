package com.studentunion.media.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 运维人员重置失败任务的审计原因。
 *
 * @param reason 管理员重新排队失败任务的审计原因，须非空白且最多 500 个字符
 */
record MediaRetryRequest(@NotBlank @Size(min = 1, max = 500) String reason) {}
