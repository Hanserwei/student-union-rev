package com.studentunion.content.domain;

import org.jspecify.annotations.Nullable;

/** 编辑稿的共用文案和封面。正文支持 HTTPS Markdown 导航，封面单独校验。 */
public record EditorialArticle(String title, String summary, String body, @Nullable String coverUrl) {
    /** 接收必填文案与可选 HTTPS 封面。 */
    public EditorialArticle {
        title = EditorialText.required(title);
        summary = EditorialText.required(summary);
        body = EditorialText.body(body);
        coverUrl = EditorialText.optionalUrl(coverUrl);
    }
}
