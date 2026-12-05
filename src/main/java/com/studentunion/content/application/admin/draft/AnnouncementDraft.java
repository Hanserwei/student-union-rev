package com.studentunion.content.application.admin.draft;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.EditorialArticle;
import com.studentunion.content.domain.announcement.AnnouncementCategory;
import com.studentunion.content.domain.announcement.AnnouncementLink;

/**
 * 公告整包编辑参数，创建时尚无持久化版本，修订时必须提供当前版本。
 *
 * @param cityCode 稿件归属的站点代码，空值表示面向全部城市
 * @param category 公告的编辑分类，用于区分官方公告、新人发布和周报
 * @param title 向读者展示的稿件标题
 * @param summary 列表卡片展示的稿件摘要
 * @param body 文章的 CommonMark 正文，链接和图片地址须使用 HTTPS
 * @param coverUrl 稿件封面的 HTTPS 地址，空值表示未配置封面
 * @param thumbnailUrl 公告卡片预览图的 HTTPS 地址，空值表示未配置预览图
 * @param sourceName 公告卡片公开展示的发布来源名称
 * @param sourceAvatarUrl 发布来源头像的 HTTPS 地址，空值表示未设置头像
 * @param topics 公告话题标签，按输入顺序保存，省略时取空列表
 * @param referencedListingCodes 供站内导航的档案展示编号，省略时清空引用，目标可见性在打开时校验
 * @param externalLinks 有序 HTTPS 站外导航，省略时保存空列表
 * @param pinned 公告是否优先于普通公告展示
 * @param pinOrder 同一置顶标记下的排列序号，从零开始，较小值在前
 * @param expectedVersion 创建时可省略或传零，修订时须传回读取稿件时的聚合版本
 */
public record AnnouncementDraft(
        @Nullable String cityCode,
        @NotNull AnnouncementCategory category,
        @NotBlank String title,
        @NotBlank String summary,
        @NotBlank String body,
        @Nullable String coverUrl,
        @Nullable String thumbnailUrl,
        @NotBlank String sourceName,
        @Nullable String sourceAvatarUrl,
        @Nullable List<@NotBlank String> topics,
        @Nullable List<@NotBlank String> referencedListingCodes,
        @Nullable List<@NotNull AnnouncementLink> externalLinks,
        boolean pinned,
        @PositiveOrZero int pinOrder,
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
