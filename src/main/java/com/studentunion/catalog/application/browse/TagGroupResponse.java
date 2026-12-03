package com.studentunion.catalog.application.browse;

import java.util.List;
import java.util.UUID;

/** 启用分组及其有序标签，空分组保留用于展示配置。 */
public record TagGroupResponse(UUID id, String code, String name, boolean multiSelect, List<TagSummary> tags) {
}
