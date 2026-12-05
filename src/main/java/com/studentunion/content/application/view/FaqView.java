package com.studentunion.content.application.view;

import java.time.Instant;
import java.util.UUID;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

import com.studentunion.content.domain.EditorialText;

/**
 * 公开问答附官方解答修订时间。
 *
 * @param id 问答的稳定标识，用于定位该条内容
 * @param question 公开问答列表展示的问题文本
 * @param answer 官方解答的 CommonMark 正文，链接及图片须使用 HTTPS
 * @param sortOrder 展示顺序，从零开始，较小值在前
 * @param updatedAt 问答内容最近一次修订的 UTC 时刻
 * @param category 问答的检索与展示分类，空字符串表示未分类
 * @param keywords 用于检索该问题与解答的词条，空列表表示未设置关键词
 */
public record FaqView(
        UUID id,
        String question,
        @Schema(description = "CommonMark 正文，链接与图片仅支持 HTTPS。请按标准 CommonMark 渲染，关闭原生 HTML 和额外的自动链接扩展。")
        String answer,
        int sortOrder,
        Instant updatedAt,
        String category,
        List<String> keywords) {
    /** 直接导入的数据也要在生成公开投影时通过正文校验。 */
    public FaqView {
        answer = EditorialText.body(answer);
        keywords = List.copyOf(keywords);
    }
}
