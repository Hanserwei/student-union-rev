package com.studentunion.region;

import java.util.UUID;

/**
 * 跨模块读取的同城行政区资料，供启用项筛选及档案历史地名展示。
 *
 * @param id 行政区全局 UUID，可用于核对档案地址的城市归属
 * @param code 所属城市内唯一的行政区代码
 * @param name 档案展示或筛选菜单使用的行政区名称
 */
public record DistrictSummary(
        UUID id,
        String code,
        String name) {
}
