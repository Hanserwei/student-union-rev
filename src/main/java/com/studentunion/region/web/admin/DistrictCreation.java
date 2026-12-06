package com.studentunion.region.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/**
 * 行政区编码在路径所属城市内唯一。
 *
 * @param code 所属城市内唯一且非空白的行政区代码
 * @param name 用于筛选和档案展示的非空白行政区名称
 * @param enabled 新建行政区是否立即开放选择
 * @param sortOrder 同城行政区的非负排序值，越小越靠前；省略时追加到末尾
 * @param expectedVersion 创建时仅接受空值或零，表示客户端预期此行政区尚不存在
 */
record DistrictCreation(
        @NotBlank String code,
        @NotBlank String name,
        boolean enabled,
        @Nullable @PositiveOrZero Integer sortOrder,
        @Nullable Long expectedVersion) {
}
