package com.studentunion.catalog.application.browse;

import com.studentunion.catalog.AvailabilityStatus;

/**
 * 即时搜索的轻量候选，在同一城市内以展示编号导航至详情。
 *
 * @param displayCode 档案在所属城市当前使用的展示编号，用于生成详情路径
 * @param stageName 档案对外展示的花名
 * @param districtName 档案所属行政区的展示名称，行政区停用后仍可用于定位
 * @param landmark 供访客辨认位置的公开地标文案
 * @param availabilityStatus 档案的营业状态，与发布和合规核验分别维护
 */
public record ListingSuggestion(
        String displayCode,
        String stageName,
        String districtName,
        String landmark,
        AvailabilityStatus availabilityStatus) {
}
