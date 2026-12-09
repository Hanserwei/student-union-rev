package com.studentunion.shared.web.batch;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.jspecify.annotations.Nullable;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.domain.CityCode;

/**
 * 要求所选目标统一置顶或取消置顶，可限定目标所属城市。
 * @param pinned 各目标统一采用的置顶状态
 * @param cityCode 可选的归属核对条件，省略时按各目标标识定位
 * @param items 各目标的标识及已读版本，按请求顺序处理
 */
public record BatchPinRequest(
        @NotNull Boolean pinned,
        @Nullable @Pattern(regexp = CityCode.REGEX) String cityCode,
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE)
        List<@Valid VersionedTarget<UUID>> items) {}
