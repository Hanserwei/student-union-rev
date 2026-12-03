package com.studentunion.catalog.application.detail;

import java.util.UUID;

/** 受保护图集的元数据；私有文件由稳定 ID 和变体定位，旧源站地址永不进入此投影。 */
public record MemberMediaDescriptor(UUID id, String mediaType, boolean hasThumbnail, int sortOrder) {
}
