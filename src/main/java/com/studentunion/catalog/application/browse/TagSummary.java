package com.studentunion.catalog.application.browse;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** 可用于卡片、快捷筛选和释义弹窗的已启用标签。 */
public record TagSummary(UUID id, String code, String name, String description,
        @Nullable String supportNote, boolean quickFilter) {
}
