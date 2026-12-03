package com.studentunion.region.application.admin.view;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/** 站点完整运营资料，行政区数量含已停用记录。 */
public record AdminCity(String code, String name, String siteDomain, @Nullable String supportContactUrl,
        boolean enabled, int sortOrder, long districtCount, long version, Instant createdAt, Instant modifiedAt) {
}
