package com.studentunion.catalog.web.admin.tag;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.application.admin.tag.TagFields;

/** 以最新读取版本替换运营属性，避免覆盖另一位编辑的修改。 */
record TagUpdate(@NotNull UUID groupId, @NotBlank String code, @NotBlank String name,
        @NotNull String description, @Nullable String supportNote, boolean quickFilter, @PositiveOrZero int sortOrder,
        boolean enabled, @NotNull @PositiveOrZero Long expectedVersion) {
    TagFields fields() {
        return new TagFields(groupId, code, name, description, supportNote, quickFilter, sortOrder, enabled, expectedVersion);
    }
}
