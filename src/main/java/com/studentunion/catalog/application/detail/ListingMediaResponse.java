package com.studentunion.catalog.application.detail;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/**
 * 指定访问级别内的媒体资源，由调用用例确定可读取的范围。
 *
 * @param id 档案下这项媒体资源的稳定标识
 * @param mediaType 媒体业务类别，区分图片与视频
 * @param url 原始媒体的公开 HTTPS 地址
 * @param thumbnailUrl 公开缩略图的 HTTPS 地址，无缩略图时为空
 * @param sortOrder 媒体的非负展示顺序，数值越小越靠前
 */
public record ListingMediaResponse(
        UUID id,
        String mediaType,
        String url,
        @Nullable String thumbnailUrl,
        int sortOrder) {

    /** 媒体及缩略图进入对外响应前须通过 HTTPS 校验。 */
    public ListingMediaResponse {
        url = new ExternalUrl(url).value();
        if (thumbnailUrl != null) {
            thumbnailUrl = new ExternalUrl(thumbnailUrl).value();
        }
    }
}
