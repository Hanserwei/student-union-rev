package com.studentunion.content.application.view.editorial;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

import com.studentunion.content.application.view.LinkView;
import com.studentunion.content.domain.EditorialText;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;

/**
 * 本城可见的栏目文章与按编辑顺序排列的媒体和导航。
 *
 * @param id 娱乐文章的稳定标识，用于定位该条内容
 * @param category 所属娱乐栏目分类，决定文章归入哪个分类筛选项
 * @param title 向读者展示的稿件标题
 * @param summary 列表卡片展示的稿件摘要
 * @param coverUrl 稿件封面的 HTTPS 地址，空值表示未配置封面
 * @param featured 是否将文章列入所属城市的精选区
 * @param publishedAt 内容进入公开展示的 UTC 起点，列表仅包含已到该时刻的稿件
 * @param body 文章的 CommonMark 正文，链接和图片地址须使用 HTTPS
 * @param media 文章内的公开图片和视频，按编辑顺序展示
 * @param externalLinks 稿件附带的 HTTPS 站外导航，按编辑顺序展示
 */
public record EntertainmentDetail(
        UUID id,
        EntertainmentCategory category,
        String title,
        String summary,
        @Nullable String coverUrl,
        boolean featured,
        Instant publishedAt,
        @Schema(description = "CommonMark 正文，链接与图片仅支持 HTTPS。请按标准 CommonMark 渲染，关闭原生 HTML 和额外的自动链接扩展。")
        String body,
        List<MediaView> media,
        List<LinkView> externalLinks) {
    /** 直接导入的数据也要在生成公开投影时通过正文校验。 */
    public EntertainmentDetail {
        body = EditorialText.body(body);
    }
}
