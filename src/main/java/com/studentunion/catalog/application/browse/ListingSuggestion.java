package com.studentunion.catalog.application.browse;

import com.studentunion.catalog.AvailabilityStatus;

/** 即时搜索的轻量候选，在同一城市内以展示编号导航至详情。 */
public record ListingSuggestion(String displayCode, String stageName, String districtName, String landmark,
        AvailabilityStatus availabilityStatus) {
}
