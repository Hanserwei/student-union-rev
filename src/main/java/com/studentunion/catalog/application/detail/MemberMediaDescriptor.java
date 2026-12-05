package com.studentunion.catalog.application.detail;

import java.util.UUID;

/** 受保护图集的元数据，会员实拍原件和缩略图均由媒体标识与文件变体定位。 */
public record MemberMediaDescriptor(UUID id, String mediaType, boolean hasThumbnail, int sortOrder) {
}
