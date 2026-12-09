package com.studentunion.region.web.admin.batch;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.studentunion.shared.batch.BatchExecutionSupport;

/**
 * 各站点按自己的已读版本启停。
 *
 * @param enabled 站点的目标启用状态，停用后退出公开城市目录和可审核城市列表
 * @param items 1 至 100 个站点的城市代码和已读版本，每个代码只能出现一次
 */
record CityBatchStatusRequest(@NotNull Boolean enabled,
        @NotNull @Size(min = 1, max = BatchExecutionSupport.MAX_BATCH_SIZE) List<@NotNull @Valid CityBatchTarget> items) {}
