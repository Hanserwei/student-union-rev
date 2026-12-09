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
 * 批量启停通知，须显式选择目标状态。
 *
 * @param enabled 所选通知的目标启用状态，启用后仍按各自的生效时间窗展示
 * @param cityCode 用于核对通知归属的城市代码，省略时按通知标识定位
 * @param items 1 至 100 条通知的 UUID 和已读版本，每条通知独立提交
 */
record BatchNoticeStatusRequest(
        @NotNull Boolean enabled,
        @Nullable @Pattern(regexp = CityCode.REGEX) String cityCode,
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE)
        List<@Valid VersionedTarget<UUID>> items) {}
