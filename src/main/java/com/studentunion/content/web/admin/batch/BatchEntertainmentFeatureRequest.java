package com.studentunion.content.web.admin.batch;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;

/**
 * 对指定文章版本显式设置精选状态。
 *
 * @param featured 是否将所选娱乐文章列为精选，调整时保留原发布状态
 * @param items 1 至 100 篇文章的 UUID 和已读版本，逐篇核对版本后更新
 */
record BatchEntertainmentFeatureRequest(
        @NotNull Boolean featured,
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE)
        List<@Valid VersionedTarget<UUID>> items) {}
