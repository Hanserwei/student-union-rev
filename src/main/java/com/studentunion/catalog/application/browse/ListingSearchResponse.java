package com.studentunion.catalog.application.browse;

import com.studentunion.shared.domain.PageResult;

/**
 * 规范化关键词及其分页结果，总命中数与候选使用同一匹配规则。
 *
 * @param keyword 已去除首尾空白的检索词，长度为 1 至 80 个 Unicode 码点
 * @param results 按相关性排列的可见档案页，含完整命中总数
 */
public record ListingSearchResponse(String keyword, PageResult<ListingCardResponse> results) {
}
