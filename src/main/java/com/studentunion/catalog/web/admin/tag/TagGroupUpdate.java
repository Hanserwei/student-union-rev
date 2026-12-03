package com.studentunion.catalog.web.admin.tag;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import com.studentunion.catalog.application.admin.tag.TagGroupFields;

/** 以最新读取版本替换运营属性，避免覆盖另一位编辑的修改。 */
record TagGroupUpdate(@NotBlank String code, @NotBlank String name, boolean multiSelect,
        @PositiveOrZero int sortOrder, boolean enabled, @NotNull @PositiveOrZero Long expectedVersion) {
    TagGroupFields fields() {
        return new TagGroupFields(code, name, multiSelect, sortOrder, enabled, expectedVersion);
    }
}
