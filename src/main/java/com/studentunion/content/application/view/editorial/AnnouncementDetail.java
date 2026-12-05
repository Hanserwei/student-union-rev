package com.studentunion.content.application.view.editorial;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

import com.studentunion.content.application.view.LinkView;
import com.studentunion.content.domain.EditorialText;
import com.studentunion.content.domain.announcement.AnnouncementCategory;

/**
 * 公告详情附受限 Markdown 正文、站内档案编号和独立校验的导航目标。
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
 * @param coverUrl 稿件封面的 HTTPS 地址，空值表示未配置封面
 * @param body 文章的 CommonMark 正文，链接和图片地址须使用 HTTPS
 * @param topics 编辑提供的公告话题标签，按原顺序展示
 * @param referencedListingCodes 公告中引用的档案展示编号，打开目标时按当前可见性校验
 * @param externalLinks 稿件附带的 HTTPS 站外导航，按编辑顺序展示
 */
public record AnnouncementDetail(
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
        boolean isNew,
        @Nullable String coverUrl,
        @Schema(description = "CommonMark 正文，链接与图片仅支持 HTTPS。请按标准 CommonMark 渲染，关闭原生 HTML 和额外的自动链接扩展。")
        String body,
        List<String> topics,
        List<String> referencedListingCodes,
        List<LinkView> externalLinks) {
    /** 直接导入的数据也要在生成公开投影时通过正文校验。 */
    public AnnouncementDetail {
        body = EditorialText.body(body);
    }
}
