package com.studentunion.incentive.web.admin.batch;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;

/**
 * 为所选版本的任务规则统一启停。
 * @param enabled 目标启停状态，关闭后停止领取
 * @param items 1–100 个互不重复的任务标识及其已读版本
 */
record TaskBatchStatusRequest(
        @NotNull Boolean enabled,
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE)
        List<@NotNull @Valid VersionedTarget<UUID>> items) {}
