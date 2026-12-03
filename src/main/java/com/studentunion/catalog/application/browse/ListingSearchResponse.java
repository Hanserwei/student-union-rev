package com.studentunion.catalog.application.browse;

import com.studentunion.shared.domain.PageResult;

/** 规范化关键词及其分页结果，总命中数与候选使用同一匹配规则。 */
public record ListingSearchResponse(String keyword, PageResult<ListingCardResponse> results) {
}
