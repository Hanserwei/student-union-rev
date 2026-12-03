package com.studentunion.catalog.application.admin.tag;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** 可供运营编辑的标签快照，版本与标签聚合独立对应。 */
public record TagAdminView(UUID id, UUID groupId, String code, String name, String description,
        @Nullable String supportNote, boolean quickFilter, int sortOrder, boolean enabled, long version) {}
