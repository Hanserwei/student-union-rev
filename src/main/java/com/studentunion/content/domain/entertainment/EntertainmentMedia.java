package com.studentunion.content.domain.entertainment;

import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.content.domain.EditorialText;
import com.studentunion.shared.domain.ExternalUrl;

/** 娱乐文章从属媒体，原始资源与预览地址均使用 HTTPS。 */
@Table("entertainment_media")
public record EntertainmentMedia(EntertainmentMediaType mediaType, String url, @Nullable String thumbnailUrl) {
    /** 缺少原始媒体地址或协议无效时拒绝入库。 */
    public EntertainmentMedia {
        Objects.requireNonNull(mediaType, "缺少媒体类型");
        url = new ExternalUrl(url).value();
        thumbnailUrl = EditorialText.optionalUrl(thumbnailUrl);
    }
}
