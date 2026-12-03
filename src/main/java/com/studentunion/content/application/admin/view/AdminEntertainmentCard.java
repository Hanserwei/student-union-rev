package com.studentunion.content.application.admin.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;

/** 娱乐文章的运营列表行，包含尚未公开的版本与生效时间。 */
public record AdminEntertainmentCard(UUID id, String cityCode, EntertainmentCategory category, String title, String summary,
        @Nullable String coverUrl, boolean featured, PublishStatus publishStatus, @Nullable Instant publishedAt, long version) {
}
