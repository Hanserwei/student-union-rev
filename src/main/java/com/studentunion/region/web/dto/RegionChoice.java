package com.studentunion.region.web.dto;

import org.jspecify.annotations.Nullable;

import com.studentunion.region.CitySummary;

/** 地区切换项，选中状态由本次请求的城市代码计算。 */
public record RegionChoice(String cityCode, String name, String siteDomain, boolean current,
        @Nullable String supportContactUrl) {

    /** 将站点公开配置与本次请求的选中状态组合。 */
    public static RegionChoice from(CitySummary city, String currentCode) {
        return new RegionChoice(city.cityCode(), city.name(), city.siteDomain(), city.cityCode().equals(currentCode),
                city.supportContactUrl());
    }
}
