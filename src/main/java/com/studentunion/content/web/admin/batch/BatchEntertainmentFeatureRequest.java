package com.studentunion.content.web.admin.batch;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;

/** 对指定文章版本显式设置精选状态。 */
record BatchEntertainmentFeatureRequest(
        @NotNull Boolean featured,
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE)
        List<@Valid VersionedTarget<UUID>> items) {}
