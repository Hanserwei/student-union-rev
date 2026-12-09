package com.studentunion.identity.web.admin.batch;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.studentunion.shared.batch.BatchExecutionSupport;

/**
 * 管理员要求吊销各目标账号的有效设备。
 * @param reason 吊销原因，1–500 字且须含非空白字符
 * @param userIds 目标账号标识，按输入顺序处理，1–100 个且互不重复
 */
record BatchRevokeSessionsRequest(
        @NotBlank @Size(min = 1, max = 500) String reason,
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE, uniqueItems = true)
        List<@NotNull UUID> userIds) {}
