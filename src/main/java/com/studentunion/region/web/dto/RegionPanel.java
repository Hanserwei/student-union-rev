package com.studentunion.region.web.dto;

import java.util.List;

import com.studentunion.region.CitySummary;

/**
 * 同一快照中的当前站点与地区切换面板。
 *
 * @param currentCity 当前请求最终解析出的启用站点及公开资料
 * @param cities 所有可切换的启用城市，保留站点运营顺序并标出当前项
 */
public record RegionPanel(CitySummary currentCity, List<RegionChoice> cities) {
}
