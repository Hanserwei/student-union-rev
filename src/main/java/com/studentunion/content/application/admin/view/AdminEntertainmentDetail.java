package com.studentunion.content.application.admin.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.application.view.LinkView;
import com.studentunion.content.application.view.editorial.MediaView;
import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;

/** 娱乐文章编辑详情，同时返回有序从属资料以支持整包更新。 */
public record AdminEntertainmentDetail(UUID id, String cityCode, EntertainmentCategory category, String title, String summary,
        @Nullable String coverUrl, boolean featured, PublishStatus publishStatus, @Nullable Instant publishedAt, long version,
        String body, List<MediaView> media, List<LinkView> externalLinks) {
}
