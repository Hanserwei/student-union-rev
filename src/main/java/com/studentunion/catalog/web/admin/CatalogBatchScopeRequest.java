package com.studentunion.catalog.web.admin;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.domain.CityCode;

/**
 * 按 UUID 和已读版本操作档案或专区。
 * @param cityCode 显式核对各目标的城市归属，省略时按标识定位
 * @param items 按请求顺序逐项提交，每个 UUID 仅可出现一次
 */
public record CatalogBatchScopeRequest(
        @Nullable @Pattern(regexp = CityCode.REGEX) String cityCode,
        @NotNull @Size(min = 1, max = BatchExecutionSupport.MAX_BATCH_SIZE) List<@NotNull @Valid VersionedTarget<UUID>> items) {}
