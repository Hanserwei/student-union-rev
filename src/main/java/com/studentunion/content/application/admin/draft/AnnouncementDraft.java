package com.studentunion.content.application.admin.draft;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.EditorialArticle;
import com.studentunion.content.domain.announcement.AnnouncementCategory;
import com.studentunion.content.domain.announcement.AnnouncementLink;

/** 公告整包编辑参数，创建时尚无持久化版本，修订时必须提供当前版本。 */
public record AnnouncementDraft(@Nullable String cityCode, @NotNull AnnouncementCategory category,
        @NotBlank String title, @NotBlank String summary, @NotBlank String body, @Nullable String coverUrl,
        @Nullable String thumbnailUrl, @NotBlank String sourceName, @Nullable String sourceAvatarUrl,
        @Nullable List<@NotBlank String> topics, @Nullable List<@NotBlank String> referencedListingCodes,
        @Nullable List<@NotNull AnnouncementLink> externalLinks, boolean pinned, @PositiveOrZero int pinOrder,
        @Nullable Long expectedVersion) {
    /** 省略的多值展示字段使用空集合，维持整包替换契约。 */
    public AnnouncementDraft {
        topics = topics == null ? List.of() : topics;
        referencedListingCodes = referencedListingCodes == null ? List.of() : referencedListingCodes;
        externalLinks = externalLinks == null ? List.of() : externalLinks;
    }

    /** 在构造稿件时复用 CommonMark 与封面外链的领域校验。 */
    public EditorialArticle article() {
        return new EditorialArticle(title, summary, body, coverUrl);
    }
}
