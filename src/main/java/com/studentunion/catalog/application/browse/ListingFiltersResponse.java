package com.studentunion.catalog.application.browse;

import java.util.List;

import com.studentunion.region.DistrictSummary;

/** 当前城市可选择的行政区、标签分组和快捷入口。 */
public record ListingFiltersResponse(List<DistrictSummary> districts, List<TagGroupResponse> groups,
        List<TagSummary> quickTags) {
}
