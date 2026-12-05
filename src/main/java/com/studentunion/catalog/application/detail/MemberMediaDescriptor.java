package com.studentunion.catalog.application.detail;

import java.util.UUID;

/**
 * 受保护图集的元数据，会员实拍原件和缩略图均由媒体标识与文件变体定位。
 *
 * @param id 档案下这项媒体资源的稳定标识
 * @param mediaType 媒体业务类别，区分图片与视频
 * @param hasThumbnail 是否有可通过受保护缩略图接口读取的图片
 * @param sortOrder 媒体的非负展示顺序，数值越小越靠前
 */
public record MemberMediaDescriptor(
        UUID id,
        String mediaType,
        boolean hasThumbnail,
        int sortOrder) {
}
