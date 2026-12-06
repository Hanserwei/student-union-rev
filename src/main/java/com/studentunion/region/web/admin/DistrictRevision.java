package com.studentunion.region.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/**
 * 行政区配置修订保留编码和城市归属。
 *
 * @param name 修订后的非空白行政区展示名称
 * @param enabled 行政区是否开放选择，停用后仍可显示在历史档案上
 * @param sortOrder 同城行政区的非负排序值，越小越靠前；省略时保留原值
 * @param expectedVersion 读取行政区时取得的非负聚合版本，防止覆盖并发修订
 */
record DistrictRevision(
        @NotBlank String name,
        boolean enabled,
        @Nullable @PositiveOrZero Integer sortOrder,
        @NotNull @PositiveOrZero Long expectedVersion) {
}
