package com.studentunion.catalog.web.admin.listing;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/** 按档案版本提交完整会员实拍顺序，可附显式城市核对对象归属。 */
@Schema(description = "按档案版本提交完整的会员实拍排列。原件、缩略图和人工核验结论沿用。")
record RealShotOrderRequest(@NotNull @PositiveOrZero Long expectedVersion, @Nullable String cityCode,
        @ArraySchema(uniqueItems = true, minItems = 1) @NotEmpty List<@NotNull UUID> orderedMediaIds) {}
