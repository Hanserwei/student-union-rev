package com.studentunion.catalog.application.admin.tag;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/**
 * 分组的完整运营属性。
 *
 * @param code 标签分组的字典编码
 * @param name 筛选面板中展示的分组名称
 * @param multiSelect 筛选面板是否允许同时选择本组多个标签
 * @param sortOrder 分组的非负展示顺序，数值越小越靠前；省略时新建追加末尾，编辑保留原值
 * @param enabled 是否开放本分组，停用后所属标签退出公开筛选
 * @param expectedVersion 创建字典项时可省略或传零，修订时须核对上次读取的版本号
 */
public record TagGroupFields(
        @NotBlank String code,
        @NotBlank String name,
        boolean multiSelect,
        @Nullable @PositiveOrZero Integer sortOrder,
        boolean enabled,
        @Nullable Long expectedVersion) {}
