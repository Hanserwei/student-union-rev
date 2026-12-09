package com.studentunion.incentive.web.sync;

import java.util.List;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import com.studentunion.shared.batch.BatchExecutionSupport;

/**
 * 同一任务下的会员进度补录。
 * @param items 1–100 条累计进度，同一会员只可出现一次
 */
record TaskProgressBatchRequest(
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE)
        List<@NotNull @Valid TaskProgressBatchItem> items) {}
