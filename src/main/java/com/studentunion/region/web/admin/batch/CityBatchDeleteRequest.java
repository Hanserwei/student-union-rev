package com.studentunion.region.web.admin.batch;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.studentunion.shared.batch.BatchExecutionSupport;

/**
 * 删除理由随各站点的成功删除审计提交。
 *
 * @param reason 操作者填写的删除理由，须为 1 至 500 个字符并含非空白字符
 * @param items 1 至 100 个待删除站点的城市代码和已读版本，逐站检查停用状态和引用
 */
record CityBatchDeleteRequest(@NotBlank @Size(min = 1, max = 500) String reason,
        @NotNull @Size(min = 1, max = BatchExecutionSupport.MAX_BATCH_SIZE) List<@NotNull @Valid CityBatchTarget> items) {}
