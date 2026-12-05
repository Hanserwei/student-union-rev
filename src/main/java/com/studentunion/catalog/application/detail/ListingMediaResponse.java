package com.studentunion.catalog.application.detail;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.PublicMediaUrl;

/**
 * 指定访问级别内的媒体资源，由调用用例确定可读取的范围。
 *
 * @param id 档案下这项媒体资源的稳定标识
 * @param mediaType 媒体业务类别，区分图片与视频
 * @param url 原件的公开访问地址
 * @param thumbnailUrl 公开缩略图地址，无缩略图时为空
 * @param sortOrder 媒体的非负展示顺序，数值越小越靠前
 */
public record ListingMediaResponse(
        UUID id,
        String mediaType,
        String url,
        @Nullable String thumbnailUrl,
        int sortOrder) {

    /** 在公开投影边界再次校验媒体及缩略图地址。 */
    public ListingMediaResponse {
        url = new PublicMediaUrl(url).value();
        thumbnailUrl = PublicMediaUrl.optional(thumbnailUrl);
    }
}
