package com.studentunion.region.api;

/**
 * 全站地区目录统计，城市和行政区分别按各自的启用状态计数。
 *
 * @param totalCities 已登记的城市总数，包含停用站点
 * @param enabledCities 当前启用的城市数
 * @param totalDistricts 全部城市下已登记的行政区总数
 * @param enabledDistricts 自身标记为启用的行政区数，包含停用城市下的启用行政区
 */
public record RegionStatsSnapshot(
        long totalCities,
        long enabledCities,
        long totalDistricts,
        long enabledDistricts) {}
