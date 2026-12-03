package com.studentunion.content.application.view;

import java.time.Instant;
import java.util.UUID;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

import com.studentunion.content.domain.EditorialText;

/** 公开问答附官方解答修订时间。 */
public record FaqView(UUID id, String question,
        @Schema(description = "CommonMark 正文，链接与图片仅支持 HTTPS。请按标准 CommonMark 渲染，关闭原生 HTML 和额外的自动链接扩展。")
        String answer, int sortOrder, Instant updatedAt, String category, List<String> keywords) {
    /** 直接导入的数据也要在生成公开投影时通过正文校验。 */
    public FaqView {
        answer = EditorialText.body(answer);
        keywords = List.copyOf(keywords);
    }
}
