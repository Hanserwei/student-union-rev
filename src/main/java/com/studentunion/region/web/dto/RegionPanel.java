package com.studentunion.region.web.dto;

import java.util.List;

import com.studentunion.region.CitySummary;

/** 同一快照中的当前站点与地区切换面板。 */
public record RegionPanel(CitySummary currentCity, List<RegionChoice> cities) {
}
