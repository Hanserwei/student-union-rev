package com.studentunion.catalog.application.admin.listing.view;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.shared.domain.CityCode;

/** 审核查询必须由调用方固定所属城市；运营查询缺省城市时检索全站。 */
public record AdminListingFilter(@Nullable CityCode city, @Nullable UUID districtId,
        @Nullable PublishStatus publishStatus, @Nullable ComplianceStatus complianceStatus,
        @Nullable AvailabilityStatus availabilityStatus, @Nullable String q) {
}
