package com.studentunion.catalog.web.admin.tag;

import java.util.Objects;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.application.admin.tag.TagFields;

/**
 * 分组内待创建的单个标签，回执按输入编码与请求项对应。
 *
 * @param code 全站唯一的标签编码，也是调用方匹配单项创建回执的标识
 * @param name 展示在标签字典和筛选项中的名称
 * @param description 对外展示的标签释义，省略时保存为空串
 * @param quickFilter 是否作为快捷筛选项，省略时关闭
 * @param enabled 是否启用新标签，省略时启用
 */
record TagBatchCreateItem(@NotBlank String code, @NotBlank String name, @Nullable String description,
        @Schema(defaultValue = "false") @Nullable Boolean quickFilter,
        @Schema(defaultValue = "true") @Nullable Boolean enabled) {

    TagFields fields(UUID groupId) {
        return new TagFields(groupId, code, name, Objects.requireNonNullElse(description, ""), null,
                Boolean.TRUE.equals(quickFilter), null, !Boolean.FALSE.equals(enabled), null);
    }
}
