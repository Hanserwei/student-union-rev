package com.studentunion.content.application.view.editorial;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.announcement.AnnouncementCategory;

/**
 * 公告流卡片，置顶位置与最近发布标记分别计算。
 *
 * @param id 公告的稳定标识，用于定位该条内容
 * @param category 公告的编辑分类，用于区分官方公告、新人发布和周报
 * @param title 向读者展示的稿件标题
 * @param summary 列表卡片展示的稿件摘要
 * @param thumbnailUrl 公告卡片预览图的 HTTPS 地址，空值表示未配置预览图
 * @param sourceName 公告卡片公开展示的发布来源名称
 * @param sourceAvatarUrl 发布来源头像的 HTTPS 地址，空值表示未设置头像
 * @param pinned 公告是否优先于普通公告展示
 * @param pinOrder 同一置顶标记下的排列序号，从零开始，较小值在前
 * @param publishedAt 内容进入公开展示的 UTC 起点，列表仅包含已到该时刻的稿件
 * @param isNew 发布时间距当前时刻未满 72 小时的公告显示新发布标记
 */
public record AnnouncementCard(
        UUID id,
        AnnouncementCategory category,
        String title,
        String summary,
        @Nullable String thumbnailUrl,
        String sourceName,
        @Nullable String sourceAvatarUrl,
        boolean pinned,
        int pinOrder,
        Instant publishedAt,
        boolean isNew) {
}
