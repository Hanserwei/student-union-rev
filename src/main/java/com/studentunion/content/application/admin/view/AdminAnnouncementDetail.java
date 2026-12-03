package com.studentunion.content.application.admin.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.application.view.LinkView;
import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.announcement.AnnouncementCategory;

/** 公告编辑详情，同时返回有序从属资料以支持整包更新。 */
public record AdminAnnouncementDetail(UUID id, @Nullable String cityCode, AnnouncementCategory category, String title,
        String summary, @Nullable String thumbnailUrl, String sourceName, @Nullable String sourceAvatarUrl,
        boolean pinned, int pinOrder, PublishStatus publishStatus, @Nullable Instant publishedAt, long version,
        String body, @Nullable String coverUrl, List<String> topics, List<String> referencedListingCodes,
        List<LinkView> externalLinks) {
}
