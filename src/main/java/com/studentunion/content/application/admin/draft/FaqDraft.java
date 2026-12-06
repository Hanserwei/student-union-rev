package com.studentunion.content.application.admin.draft;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/**
 * 问答整包编辑参数，创建时尚无持久化版本，修订时必须提供当前版本。
 *
 * @param cityCode 稿件归属的站点代码，空值表示面向全部城市
 * @param question 公开问答列表展示的问题文本
 * @param answer 官方解答的 CommonMark 正文，链接及图片须使用 HTTPS
 * @param category 问答的检索与展示分类，空字符串表示未分类
 * @param keywords 必须显式提交的检索词列表，空列表表示清空关键词
 * @param sortOrder 展示顺序，越小越靠前，省略时新建追加同范围末尾，编辑保留原值
 * @param expectedVersion 创建时可省略或传零，修订时须传回读取稿件时的聚合版本
 */
public record FaqDraft(
        @Nullable String cityCode,
        @NotBlank String question,
        @NotBlank String answer,
        @NotNull String category,
        @NotNull List<@NotBlank String> keywords,
        @Nullable @PositiveOrZero Integer sortOrder,
        @Nullable Long expectedVersion) {
}
