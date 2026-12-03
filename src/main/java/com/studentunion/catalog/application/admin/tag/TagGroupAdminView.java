package com.studentunion.catalog.application.admin.tag;

import java.util.List;
import java.util.UUID;

/** 含全部下属标签的分组，停用标签仍保留在编辑器中。 */
public record TagGroupAdminView(UUID id, String code, String name, boolean multiSelect, int sortOrder,
        boolean enabled, long version, List<TagAdminView> tags) {}
