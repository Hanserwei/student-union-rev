package com.studentunion.content.application.view.editorial;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.entertainment.EntertainmentCategory;

/** 分城栏目中可见的精选或普通卡片。 */
public record EntertainmentCard(
        UUID id, EntertainmentCategory category, String title, String summary,
        @Nullable String coverUrl, boolean featured, Instant publishedAt) {
}
