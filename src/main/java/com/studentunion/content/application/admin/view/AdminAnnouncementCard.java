package com.studentunion.content.application.admin.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.announcement.AnnouncementCategory;

/**
 * 公告的运营列表行，包含尚未公开的版本与生效时间。
 *
 * @param id 公告的稳定标识，用于定位该条内容
 * @param cityCode 稿件归属的站点代码，空值表示面向全部城市
 * @param category 公告的编辑分类，用于区分官方公告、新人发布和周报
 * @param title 向读者展示的稿件标题
 * @param summary 列表卡片展示的稿件摘要
 * @param thumbnailUrl 公告卡片预览图的 HTTPS 地址，空值表示未配置预览图
 * @param sourceName 公告卡片公开展示的发布来源名称
 * @param sourceAvatarUrl 发布来源头像的 HTTPS 地址，空值表示未设置头像
 * @param pinned 公告是否优先于普通公告展示
 * @param pinOrder 同一置顶标记下的排列序号，从零开始，较小值在前
 * @param publishStatus 稿件当前处于草稿、已发布或已下架的状态
 * @param publishedAt 稿件公开生效的 UTC 时刻，空值表示尚无发布安排，下架保留原生效时刻
 * @param version 此稿件的聚合版本，后续条件写入需回传此值
 */
public record AdminAnnouncementCard(
        UUID id,
        @Nullable String cityCode,
        AnnouncementCategory category,
        String title,
        String summary,
        @Nullable String thumbnailUrl,
        String sourceName,
        @Nullable String sourceAvatarUrl,
        boolean pinned,
        int pinOrder,
        PublishStatus publishStatus,
        @Nullable Instant publishedAt,
        long version) {
}
