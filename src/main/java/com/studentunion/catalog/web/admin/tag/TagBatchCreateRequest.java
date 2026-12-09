package com.studentunion.catalog.web.admin.tag;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.studentunion.shared.batch.BatchExecutionSupport;

/**
 * 每个新建标签都归属同一分组，按输入顺序逐项追加组内序号。
 *
 * @param groupId 接收本批标签的既有字典分组 UUID
 * @param items 1 至 50 个待创建标签，按输入编码区分各项回执
 */
record TagBatchCreateRequest(@NotNull UUID groupId,
        @NotNull @Size(min = 1, max = BatchExecutionSupport.MAX_CREATE_SIZE) List<@NotNull @Valid TagBatchCreateItem> items) {}
