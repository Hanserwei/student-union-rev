package com.studentunion.region;

import java.util.UUID;

/** 城市内已启用的行政区筛选项，UUID 在站点间唯一。 */
public record DistrictSummary(UUID id, String code, String name) {
}
