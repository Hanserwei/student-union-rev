package com.studentunion.shared.web.batch;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;

/**
 * 对所选版本执行同一操作，理由随每个成功目标的单条审计保存。
 * @param reason 审核或运营理由，须为 1–500 字的非空白文本
 * @param items 各目标的标识及已读版本，按请求顺序处理
 */
public record BatchReasonRequest(
        @NotBlank @Size(min = 1, max = 500) String reason,
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE)
        List<@Valid VersionedTarget<UUID>> items) {}
