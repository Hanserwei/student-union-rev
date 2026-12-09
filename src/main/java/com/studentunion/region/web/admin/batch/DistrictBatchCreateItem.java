package com.studentunion.region.web.admin.batch;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import org.jspecify.annotations.Nullable;

/**
 * 在路径城市下新建一个行政区。
 *
 * @param code 在所属城市内唯一的行政区编码，也是单项创建回执的标识
 * @param name 用于城市筛选和档案展示的行政区名称
 * @param enabled 新行政区是否开放选择，省略时启用
 */
record DistrictBatchCreateItem(@NotBlank String code, @NotBlank String name,
        @Schema(defaultValue = "true") @Nullable Boolean enabled) {}
