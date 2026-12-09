package com.studentunion.incentive.web.admin.batch;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;

/**
 * 发布或归档所选版本的活动。
 * @param items 1–100 个互不重复的活动标识及其已读版本
 */
record ActivityBatchRequest(
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE)
        List<@NotNull @Valid VersionedTarget<UUID>> items) {}
