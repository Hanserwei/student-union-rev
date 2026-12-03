package com.studentunion.content.application.admin.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.announcement.AnnouncementCategory;

/** 公告的运营列表行，包含尚未公开的版本与生效时间。 */
public record AdminAnnouncementCard(UUID id, @Nullable String cityCode, AnnouncementCategory category, String title,
        String summary, @Nullable String thumbnailUrl, String sourceName, @Nullable String sourceAvatarUrl,
        boolean pinned, int pinOrder, PublishStatus publishStatus, @Nullable Instant publishedAt, long version) {
}
