package com.studentunion.region;

/**
 * 仅在同城编码不存在时使用的行政区初始资料。
 * @param code 同一城市内的稳定编码
 * @param name 初始显示名称
 * @param sortOrder 初始非负排序
 */
public record DistrictSeed(String code, String name, int sortOrder) {}
