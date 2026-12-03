package com.studentunion.catalog.application.detail;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/** 指定访问级别内的媒体资源，由调用用例确定可读取的范围。 */
public record ListingMediaResponse(UUID id, String mediaType, String url, @Nullable String thumbnailUrl, int sortOrder) {

    /** 媒体及缩略图进入对外响应前须通过 HTTPS 校验。 */
    public ListingMediaResponse {
        url = new ExternalUrl(url).value();
        if (thumbnailUrl != null) {
            thumbnailUrl = new ExternalUrl(thumbnailUrl).value();
        }
    }
}
