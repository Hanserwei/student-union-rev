package com.studentunion.content.application.view.editorial;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.entertainment.EntertainmentMediaType;
import com.studentunion.shared.domain.ExternalUrl;

/** 公开娱乐文章的图片、视频和可选预览图。 */
public record MediaView(
        EntertainmentMediaType mediaType, String url, @Nullable String thumbnailUrl) {
    /** 公开序列化的媒体地址仅允许 HTTPS。 */
    public MediaView {
        url = new ExternalUrl(url).value();
        thumbnailUrl = thumbnailUrl == null ? null : new ExternalUrl(thumbnailUrl).value();
    }
}
