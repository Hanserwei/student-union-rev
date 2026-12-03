package com.studentunion.content.application.view.editorial;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

import com.studentunion.content.application.view.LinkView;
import com.studentunion.content.domain.EditorialText;
import com.studentunion.content.domain.announcement.AnnouncementCategory;

/** 公告详情附受限 Markdown 正文、站内档案编号和独立校验的导航目标。 */
public record AnnouncementDetail(
        UUID id, AnnouncementCategory category, String title, String summary,
        @Nullable String thumbnailUrl, String sourceName, @Nullable String sourceAvatarUrl,
        boolean pinned, int pinOrder, Instant publishedAt, boolean isNew, @Nullable String coverUrl,
        @Schema(description = "CommonMark 正文，链接与图片仅支持 HTTPS。请按标准 CommonMark 渲染，关闭原生 HTML 和额外的自动链接扩展。")
        String body, List<String> topics, List<String> referencedListingCodes,
        List<LinkView> externalLinks) {
    /** 直接导入的数据也要在生成公开投影时通过正文校验。 */
    public AnnouncementDetail {
        body = EditorialText.body(body);
    }
}
