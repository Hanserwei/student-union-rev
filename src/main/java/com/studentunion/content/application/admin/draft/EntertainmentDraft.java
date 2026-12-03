package com.studentunion.content.application.admin.draft;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.EditorialArticle;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;
import com.studentunion.content.domain.entertainment.EntertainmentLink;
import com.studentunion.content.domain.entertainment.EntertainmentMedia;

/** 娱乐文章整包编辑参数，创建时尚无持久化版本，修订时必须提供当前版本。 */
public record EntertainmentDraft(@NotBlank String cityCode, @NotNull EntertainmentCategory category,
        @NotBlank String title, @NotBlank String summary, @NotBlank String body, @Nullable String coverUrl,
        boolean featured, @Nullable List<@NotNull EntertainmentMedia> media,
        @Nullable List<@NotNull EntertainmentLink> externalLinks, @Nullable Long expectedVersion) {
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
