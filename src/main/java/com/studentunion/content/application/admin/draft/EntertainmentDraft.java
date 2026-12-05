package com.studentunion.content.application.admin.draft;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.EditorialArticle;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;
import com.studentunion.content.domain.entertainment.EntertainmentLink;
import com.studentunion.content.domain.entertainment.EntertainmentMedia;

/**
 * 娱乐文章整包编辑参数，创建时尚无持久化版本，修订时必须提供当前版本。
 *
 * @param cityCode 娱乐文章归属的站点代码，栏目按该城筛选
 * @param category 所属娱乐栏目分类，决定文章归入哪个分类筛选项
 * @param title 向读者展示的稿件标题
 * @param summary 列表卡片展示的稿件摘要
 * @param body 文章的 CommonMark 正文，链接和图片地址须使用 HTTPS
 * @param coverUrl 稿件封面的 HTTPS 地址，空值表示未配置封面
 * @param featured 是否将文章列入所属城市的精选区
 * @param media 文章的有序图片与视频素材，省略时保存空列表
 * @param externalLinks 文章的有序 HTTPS 站外导航，省略时保存空列表
 * @param expectedVersion 创建时可省略或传零，修订时须传回读取稿件时的聚合版本
 */
public record EntertainmentDraft(
        @NotBlank String cityCode,
        @NotNull EntertainmentCategory category,
        @NotBlank String title,
        @NotBlank String summary,
        @NotBlank String body,
        @Nullable String coverUrl,
        boolean featured,
        @Nullable List<@NotNull EntertainmentMedia> media,
        @Nullable List<@NotNull EntertainmentLink> externalLinks,
        @Nullable Long expectedVersion) {
    /** 素材及导航按请求中的展示顺序保存。 */
    public EntertainmentDraft {
        media = media == null ? List.of() : media;
        externalLinks = externalLinks == null ? List.of() : externalLinks;
    }

    /** 通过领域构造器校验正文中的外链、HTML 和独立封面。 */
    public EditorialArticle article() {
        return new EditorialArticle(title, summary, body, coverUrl);
    }
}
