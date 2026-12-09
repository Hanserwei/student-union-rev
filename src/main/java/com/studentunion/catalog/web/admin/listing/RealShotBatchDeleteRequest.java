package com.studentunion.catalog.web.admin.listing;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.shared.domain.CityCode;

/**
 * 所有实拍共用一次档案版本校验，任一归属错误使整个操作回滚。
 *
 * @param expectedVersion 操作者读取的档案版本，同批所有实拍共用这个版本
 * @param cityCode 用于核对档案归属的城市代码，省略时按路径中的档案标识定位
 * @param mediaIds 同一档案内要移除的会员实拍 UUID，须提供 1 至 50 个不同标识
 */
record RealShotBatchDeleteRequest(
        @NotNull @PositiveOrZero Long expectedVersion, @Nullable @Pattern(regexp = CityCode.REGEX) String cityCode,
        @ArraySchema(uniqueItems = true, minItems = 1, maxItems = Listing.MAX_REAL_SHOT_DELETIONS)
        @NotNull @Size(min = 1, max = Listing.MAX_REAL_SHOT_DELETIONS) List<@NotNull UUID> mediaIds) {}
