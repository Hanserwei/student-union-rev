package com.studentunion.region.application.admin.view;

/** 全站目录规模，城市与行政区的启用数分别按自身开关计算。 */
public record AdminRegionStats(long totalCities, long enabledCities, long totalDistricts, long enabledDistricts) {}
