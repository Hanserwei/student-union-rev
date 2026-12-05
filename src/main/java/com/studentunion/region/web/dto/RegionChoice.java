package com.studentunion.region.web.dto;

import org.jspecify.annotations.Nullable;

import com.studentunion.region.CitySummary;

/**
 * 地区切换项，选中状态由本次请求的城市代码计算。
 *
 * @param cityCode 用于切换请求路由的启用城市代码
 * @param name 切换面板中的城市展示名
 * @param siteDomain 该城市已登记的站点主机名
 * @param current 此选项是否对应当前请求的路由城市
 * @param supportContactUrl 此城市的公开 HTTPS 客服入口，未配置时为空
 */
public record RegionChoice(
        String cityCode,
        String name,
        String siteDomain,
        boolean current,
        @Nullable String supportContactUrl) {

    /** 将站点公开配置与本次请求的选中状态组合。 */
    public static RegionChoice from(CitySummary city, String currentCode) {
        return new RegionChoice(city.cityCode(), city.name(), city.siteDomain(), city.cityCode().equals(currentCode),
                city.supportContactUrl());
    }
}
