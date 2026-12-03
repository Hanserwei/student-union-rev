package com.studentunion.content.application.view.editorial;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.announcement.AnnouncementCategory;

/** 公告流卡片，置顶位置与最近发布标记分别计算。 */
public record AnnouncementCard(
        UUID id, AnnouncementCategory category, String title, String summary,
        @Nullable String thumbnailUrl, String sourceName, @Nullable String sourceAvatarUrl,
        boolean pinned, int pinOrder, Instant publishedAt, boolean isNew) {
}
