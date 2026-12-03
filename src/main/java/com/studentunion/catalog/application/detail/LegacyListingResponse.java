package com.studentunion.catalog.application.detail;

/** 历史城市路径解析后的规范编号及同一快照内的公开详情。 */
public record LegacyListingResponse(String cityCode, String canonicalDisplayCode, ListingDetailResponse detail) {
}
