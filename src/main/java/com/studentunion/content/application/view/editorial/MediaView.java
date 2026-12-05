package com.studentunion.content.application.view.editorial;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.entertainment.EntertainmentMediaType;
import com.studentunion.shared.domain.PublicMediaUrl;

/**
 * 公开娱乐文章的图片、视频和可选预览图。
 *
 * @param mediaType 公开素材的种类，可为图片或视频
 * @param url 图片或视频原件的公开访问地址
 * @param thumbnailUrl 素材预览图的公开媒体地址，空值表示未提供缩略图
 */
public record MediaView(
        EntertainmentMediaType mediaType,
        String url,
        @Nullable String thumbnailUrl) {
    /** 对外投影再次校验原件与缩略图的公开媒体地址。 */
    public MediaView {
        url = new PublicMediaUrl(url).value();
        thumbnailUrl = PublicMediaUrl.optional(thumbnailUrl);
    }
}
