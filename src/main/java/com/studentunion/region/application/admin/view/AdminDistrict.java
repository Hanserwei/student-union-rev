package com.studentunion.region.application.admin.view;

import java.time.Instant;
import java.util.UUID;

/** 同城行政区配置，版本供后续编辑核对。 */
public record AdminDistrict(UUID id, String cityCode, String code, String name, boolean enabled,
        int sortOrder, long version, Instant createdAt, Instant modifiedAt) {
}
