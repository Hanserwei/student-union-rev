package com.studentunion.catalog.application.browse;

import java.util.List;

import com.studentunion.region.DistrictSummary;

/**
 * 当前城市可选择的行政区、标签分组和快捷入口。
 *
 * @param districts 本城当前启用、可用于车库筛选的行政区选项
 * @param groups 启用的标签分组及其可选标签，按字典配置展示
 * @param quickTags 可直接作为快捷条件使用的已启用标签
 */
public record ListingFiltersResponse(
        List<DistrictSummary> districts,
        List<TagGroupResponse> groups,
        List<TagSummary> quickTags) {
}
