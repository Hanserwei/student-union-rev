package com.studentunion.region.web.admin.batch;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;

/**
 * 批量启停仅更新路径城市内的行政区。
 *
 * @param enabled 所选行政区的目标启用状态，停用后仍可在历史档案上展示地名
 * @param items 1 至 100 个行政区的 UUID 和已读版本，逐项核对路径城市归属
 */
record DistrictBatchStatusRequest(@NotNull Boolean enabled,
        @NotNull @Size(min = 1, max = BatchExecutionSupport.MAX_BATCH_SIZE) List<@NotNull @Valid VersionedTarget<UUID>> items) {}
