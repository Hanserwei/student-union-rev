package com.studentunion.content.domain;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.PublicMediaUrl;

/**
 * 编辑稿的共用文案和封面。正文支持 HTTPS Markdown 导航，封面单独校验。
 *
 * @param title 向读者展示的稿件标题
 * @param summary 列表卡片展示的稿件摘要
 * @param body 文章的 CommonMark 正文，链接和图片地址须使用 HTTPS
 * @param coverUrl 稿件封面的公开媒体地址，空值表示未配置封面
 */
public record EditorialArticle(
        String title,
        String summary,
        String body,
        @Nullable String coverUrl) {
    /** 接收必填文案与可选公开媒体封面。 */
    public EditorialArticle {
        title = EditorialText.required(title);
        summary = EditorialText.required(summary);
        body = EditorialText.body(body);
        coverUrl = PublicMediaUrl.optional(coverUrl);
    }
}
