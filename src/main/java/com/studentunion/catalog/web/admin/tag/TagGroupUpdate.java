package com.studentunion.catalog.web.admin.tag;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.application.admin.tag.TagGroupFields;

/**
 * 以最新读取版本替换运营属性，避免覆盖另一位编辑的修改。
 *
 * @param code 标签分组的字典编码
 * @param name 筛选面板中展示的分组名称
 * @param multiSelect 筛选面板是否允许同时选择本组多个标签
 * @param sortOrder 分组的非负展示顺序，数值越小越靠前；省略时保留原值
 * @param enabled 是否开放本分组，停用后所属标签退出公开筛选
 * @param expectedVersion 客户端读取该聚合时取得的非负版本号，用于拒绝覆盖并发修改
 */
record TagGroupUpdate(
        @NotBlank String code,
        @NotBlank String name,
        boolean multiSelect,
        @Nullable @PositiveOrZero Integer sortOrder,
        boolean enabled,
        @NotNull @PositiveOrZero Long expectedVersion) {
    TagGroupFields fields() {
        return new TagGroupFields(code, name, multiSelect, sortOrder, enabled, expectedVersion);
    }
}
