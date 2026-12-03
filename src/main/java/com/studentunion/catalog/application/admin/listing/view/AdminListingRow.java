package com.studentunion.catalog.application.admin.listing.view;

import java.time.Instant;
import java.util.UUID;

/** 工作台分页摘要携带当前版本，跨页顺序由最近修改时间及标识稳定确定。 */
public record AdminListingRow(UUID id, String cityCode, UUID districtId, String displayCode, String stageName,
        String landmark, String availabilityStatus, String publishStatus, String complianceStatus,
        Instant modifiedAt, long version) {
}
