package com.studentunion.catalog;

import java.util.UUID;

import com.studentunion.shared.domain.CityCode;

/** 档案当前的归属、展示编号及花名，供历史报告在档案下架或复审后继续定位。 */
public record ListingIdentitySummary(UUID listingId, CityCode cityCode, String displayCode, String stageName) {}
