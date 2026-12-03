package com.studentunion.catalog;

import java.util.UUID;

import com.studentunion.shared.domain.CityCode;

/** 跨模块可引用的已发布且经核验档案标识。业务状态为休息中的档案仍可被引用。 */
public record PublishedListingRef(UUID listingId, CityCode cityCode, String displayCode, String stageName,
        AvailabilityStatus availabilityStatus) {
}
