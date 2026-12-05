package com.studentunion.region.application.admin.view;

/**
 * 全站目录规模，城市与行政区的启用数分别按自身开关计算。
 *
 * @param totalCities 已登记城市总数，包含停用站点
 * @param enabledCities 当前标为启用的城市数
 * @param totalDistricts 所有站点已登记的行政区总数
 * @param enabledDistricts 自身标为启用的行政区数，按行政区状态独立统计
 */
public record AdminRegionStats(
        long totalCities,
        long enabledCities,
        long totalDistricts,
        long enabledDistricts) {}
