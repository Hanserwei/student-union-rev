package com.studentunion.catalog.application.browse;

import java.util.List;
import java.util.UUID;

/**
 * 启用分组及其有序标签，空分组保留用于展示配置。
 *
 * @param id 标签分组的稳定标识，用于归集所属字典项
 * @param code 标签分组的字典编码
 * @param name 筛选面板中展示的分组名称
 * @param multiSelect 筛选面板是否允许同时选择本组多个标签
 * @param tags 该启用分组内按展示顺序排列的可选标签，可为空列表
 */
public record TagGroupResponse(
        UUID id,
        String code,
        String name,
        boolean multiSelect,
        List<TagSummary> tags) {
}
