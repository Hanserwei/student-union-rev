package com.studentunion.catalog.web.admin.tag;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.application.admin.tag.TagFields;

/**
 * 以最新读取版本替换运营属性，避免覆盖另一位编辑的修改。
 *
 * @param groupId 标签所属字典分组的标识
 * @param code 标签的稳定字典编码，可供公开筛选或识别标签
 * @param name 在卡片或筛选项上展示的标签名称
 * @param description 供访客阅读的标签释义，未填写时为空串
 * @param supportNote 随标签释义展示的扶持说明，未配置时为空
 * @param quickFilter 该标签是否可在启用时作为车库快捷筛选入口
 * @param sortOrder 标签的非负展示顺序，数值越小越靠前；省略时保留原值
 * @param enabled 是否启用该标签，公开展示还要求所属分组已启用
 * @param expectedVersion 客户端读取该聚合时取得的非负版本号，用于拒绝覆盖并发修改
 */
record TagUpdate(
        @NotNull UUID groupId,
        @NotBlank String code,
        @NotBlank String name,
        @NotNull String description,
        @Nullable String supportNote,
        boolean quickFilter,
        @Nullable @PositiveOrZero Integer sortOrder,
        boolean enabled,
        @NotNull @PositiveOrZero Long expectedVersion) {
    TagFields fields() {
        return new TagFields(groupId, code, name, description, supportNote, quickFilter, sortOrder, enabled,
                expectedVersion);
    }
}
