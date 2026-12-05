package com.studentunion.catalog.web;

import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.web.util.UriComponentsBuilder;

import com.studentunion.catalog.application.detail.MemberMediaDescriptor;
import com.studentunion.shared.domain.CityCode;

/**
 * 会员图集的同源资源地址。浏览器读取原图或缩略图时必须再次携带有效会话。
 *
 * @param id 档案下这项媒体资源的稳定标识
 * @param mediaType 媒体业务类别，区分图片与视频
 * @param url 凭会话和档案可见性校验读取实拍原件的同源路径
 * @param thumbnailUrl 受保护的同源缩略图路径，没有私有缩略图时为空
 * @param sortOrder 媒体的非负展示顺序，数值越小越靠前
 */
record MemberRealShotResponse(
        UUID id,
        String mediaType,
        String url,
        @Nullable String thumbnailUrl,
        int sortOrder) {

    static MemberRealShotResponse from(CityCode city, String code, MemberMediaDescriptor media) {
        // 城市保留在路径中，让没有自定义 X-City-Code 的 img/video 请求仍可找到正确档案。
        String base = UriComponentsBuilder.fromPath("/api/v1/cities")
                .pathSegment(city.value(), "listings", code, "real-shots", media.id().toString())
                .build().encode().toUriString();
        return new MemberRealShotResponse(media.id(), media.mediaType(), base + "/original",
                media.hasThumbnail() ? base + "/thumbnail" : null, media.sortOrder());
    }
}
