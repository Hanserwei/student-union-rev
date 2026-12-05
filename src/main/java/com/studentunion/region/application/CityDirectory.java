package com.studentunion.region.application;

import java.util.List;

import com.studentunion.region.CitySummary;

/**
 * 同一批启用城市中确定的路由站点与完整目录。
 *
 * @param current 当前请求的路由城市所对应的启用站点
 * @param cities 可切换的启用站点，按运营顺序及城市代码稳定排列
 */
public record CityDirectory(CitySummary current, List<CitySummary> cities) {
}
