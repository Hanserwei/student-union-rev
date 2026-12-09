package com.studentunion.content.web.admin.batch;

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
 * 按标识操作所选稿件，可附城市核对每份稿件的归属。
 *
 * @param cityCode 显式限定稿件所属城市，省略时按稿件标识定位
 * @param items 1 至 100 份稿件的 UUID 和已读版本，回执顺序与此列表一致
 */
record BatchContentScopeRequest(
        @Nullable @Pattern(regexp = CityCode.REGEX) String cityCode,
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE)
        List<@Valid VersionedTarget<UUID>> items) {}
