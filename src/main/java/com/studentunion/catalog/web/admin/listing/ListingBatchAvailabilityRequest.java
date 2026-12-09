package com.studentunion.catalog.web.admin.listing;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.domain.CityCode;

/**
 * 仅调整所选档案的营业状态，核验结论继续有效。
 *
 * @param availabilityStatus 本批档案统一设置的营业状态，可选营业、休息或未知
 * @param cityCode 用于核对档案归属的城市代码，省略时按档案标识定位
 * @param items 1 至 100 份档案的 UUID 和已读版本，每份档案独立更新
 */
record ListingBatchAvailabilityRequest(
        @NotNull AvailabilityStatus availabilityStatus, @Nullable @Pattern(regexp = CityCode.REGEX) String cityCode,
        @NotNull @Size(min = 1, max = BatchExecutionSupport.MAX_BATCH_SIZE) List<@NotNull @Valid VersionedTarget<UUID>> items) {}
