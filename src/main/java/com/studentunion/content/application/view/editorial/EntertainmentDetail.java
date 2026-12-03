package com.studentunion.content.application.view.editorial;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

import com.studentunion.content.application.view.LinkView;
import com.studentunion.content.domain.EditorialText;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;

/** 本城可见的栏目文章与按编辑顺序排列的媒体和导航。 */
public record EntertainmentDetail(
        UUID id, EntertainmentCategory category, String title, String summary,
        @Nullable String coverUrl, boolean featured, Instant publishedAt,
        @Schema(description = "CommonMark 正文，链接与图片仅支持 HTTPS。请按标准 CommonMark 渲染，关闭原生 HTML 和额外的自动链接扩展。")
        String body, List<MediaView> media, List<LinkView> externalLinks) {
    /** 直接导入的数据也要在生成公开投影时通过正文校验。 */
    public EntertainmentDetail {
        body = EditorialText.body(body);
    }
}
