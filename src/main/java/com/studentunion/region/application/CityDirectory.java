package com.studentunion.region.application;

import java.util.List;

import com.studentunion.region.CitySummary;

/** 同一批启用城市中确定的路由站点与完整目录。 */
public record CityDirectory(CitySummary current, List<CitySummary> cities) {
}
