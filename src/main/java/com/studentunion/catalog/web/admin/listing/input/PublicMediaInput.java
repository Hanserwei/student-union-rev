package com.studentunion.catalog.web.admin.listing.input;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.shared.domain.AccessLevel;

/**
 * 封面集合仅能登记公开 HTTPS 来源；访问等级由此写入口固定。
 *
 * @param mediaType 媒体业务类别，区分图片与视频
 * @param url 原始媒体的公开 HTTPS 地址
 * @param thumbnailUrl 公开缩略图的 HTTPS 地址，无缩略图时为空
 * @param sortOrder 媒体的非负展示顺序，数值越小越靠前
 */
public record PublicMediaInput(
        @NotNull MediaType mediaType,
        @NotBlank String url,
        @Nullable String thumbnailUrl,
        int sortOrder) {

    ListingMedia toCover() {
        return new ListingMedia(UUID.randomUUID(), AccessLevel.PUBLIC, mediaType, url, thumbnailUrl, sortOrder, false);
    }
}
