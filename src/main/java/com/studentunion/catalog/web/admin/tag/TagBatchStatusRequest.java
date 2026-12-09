package com.studentunion.catalog.web.admin.tag;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;

/**
 * 对所选标签修改至少一个状态标志，服务在首项事务前校验该条件。
 *
 * @param enabled 各标签的目标启用状态，省略或传空时沿用各自原值
 * @param quickFilter 各标签的目标快捷筛选标志，省略或传空时沿用各自原值
 * @param items 1 至 100 个标签的 UUID 和已读版本，按输入顺序返回更新结果
 */
@Schema(description = "enabled 与 quickFilter 至少提供一个非空布尔值。")
record TagBatchStatusRequest(@Nullable Boolean enabled, @Nullable Boolean quickFilter,
        @NotNull @Size(min = 1, max = BatchExecutionSupport.MAX_BATCH_SIZE) List<@NotNull @Valid VersionedTarget<UUID>> items) {}
