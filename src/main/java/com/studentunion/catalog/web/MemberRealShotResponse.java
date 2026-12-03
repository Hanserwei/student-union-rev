package com.studentunion.catalog.web;

import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.web.util.UriComponentsBuilder;

import com.studentunion.catalog.application.detail.MemberMediaDescriptor;
import com.studentunion.shared.domain.CityCode;

/** 会员图集的同源资源地址。浏览器读取原图或缩略图时必须再次携带有效会话。 */
record MemberRealShotResponse(UUID id, String mediaType, String url, @Nullable String thumbnailUrl, int sortOrder) {

    static MemberRealShotResponse from(CityCode city, String code, MemberMediaDescriptor media) {
        // 城市保留在路径中，让没有自定义 X-City-Code 的 img/video 请求仍可找到正确档案。
        String base = UriComponentsBuilder.fromPath("/api/v1/cities")
                .pathSegment(city.value(), "listings", code, "real-shots", media.id().toString())
                .build().encode().toUriString();
        return new MemberRealShotResponse(media.id(), media.mediaType(), base + "/original",
                media.hasThumbnail() ? base + "/thumbnail" : null, media.sortOrder());
    }
}
