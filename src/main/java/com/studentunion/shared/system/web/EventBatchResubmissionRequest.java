package com.studentunion.shared.system.web;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.studentunion.shared.batch.BatchExecutionSupport;

/**
 * 勾选发布记录重新投递，所有成功项共用本次操作原因。
 * @param reason 管理员填写的审计原因，须含非空白字符且最多 500 字
 * @param publicationIds 按请求顺序执行的 1–100 个互不重复的Modulith 发布记录标识
 */
record EventBatchResubmissionRequest(@NotBlank @Size(min = 1, max = 500) String reason,
        @NotNull @Size(min = 1, max = BatchExecutionSupport.MAX_BATCH_SIZE) @ArraySchema(uniqueItems = true)
        List<@NotNull UUID> publicationIds) {}
