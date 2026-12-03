package com.studentunion.shared.security;

import java.util.Set;

import com.studentunion.shared.domain.CityCode;

/** 审核按启用站点限定工作范围。地区模块提供目录，使共享授权策略独立于地区表与仓储。 */
@FunctionalInterface
public interface ReviewCityDirectory {
    /** 返回当前启用的城市快照，用于审核授权及跨城待办。 */
    Set<CityCode> enabledCities();
}
