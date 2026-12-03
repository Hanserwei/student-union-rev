package com.studentunion.content.application.admin.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.application.view.LinkView;

/** 通知编辑行，含完整正文、导航、展示范围及时间窗。 */
public record AdminNotice(UUID id, @Nullable String cityCode, String title, String summary, String content,
        Instant startsAt, @Nullable Instant endsAt, boolean enabled, int sortOrder, List<LinkView> links, long version) {
}
