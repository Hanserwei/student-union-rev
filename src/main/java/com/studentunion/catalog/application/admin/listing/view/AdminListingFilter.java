package com.studentunion.catalog.application.admin.listing.view;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.shared.domain.CityCode;

/**
 * 审核查询必须由调用方固定所属城市；运营查询缺省城市时检索全站。
 *
 * @param city 工作台查询的城市范围，运营查询为空时覆盖全站，审核查询取授权城市
 * @param districtId 限定的行政区标识，为空时包含所选范围内全部行政区
 * @param publishStatus 要检索的发布状态，为空时包含全部发布状态
 * @param complianceStatus 要检索的核验结论，为空时包含全部合规状态
 * @param availabilityStatus 要检索的营业状态，为空时包含全部营业状态
 * @param q 按编号、花名或地标字面匹配的关键词，为空时跳过文本筛选
 */
public record AdminListingFilter(
        @Nullable CityCode city,
        @Nullable UUID districtId,
        @Nullable PublishStatus publishStatus,
        @Nullable ComplianceStatus complianceStatus,
        @Nullable AvailabilityStatus availabilityStatus,
        @Nullable String q) {
}
