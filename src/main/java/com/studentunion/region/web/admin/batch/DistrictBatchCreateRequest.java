package com.studentunion.region.web.admin.batch;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.studentunion.shared.batch.BatchExecutionSupport;

/**
 * 行政区在路径城市内逐项创建，按请求顺序追加到该城目录末尾。
 *
 * @param items 1 至 50 个待创建行政区，批内编码唯一，每项按所属城市分配展示序号
 */
record DistrictBatchCreateRequest(
        @NotNull @Size(min = 1, max = BatchExecutionSupport.MAX_CREATE_SIZE) List<@NotNull @Valid DistrictBatchCreateItem> items) {}
