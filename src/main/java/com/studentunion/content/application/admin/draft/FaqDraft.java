package com.studentunion.content.application.admin.draft;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/** 问答整包编辑参数，创建时尚无持久化版本，修订时必须提供当前版本。 */
public record FaqDraft(@Nullable String cityCode, @NotBlank String question, @NotBlank String answer,
        @Nullable String category, @Nullable List<@NotBlank String> keywords, @PositiveOrZero int sortOrder,
        @Nullable Long expectedVersion) {
    /** 兼容 V10 以前无分类、无关键词的问答。 */
    public FaqDraft {
        category = category == null ? "" : category;
        keywords = keywords == null ? List.of() : keywords;
    }
}
