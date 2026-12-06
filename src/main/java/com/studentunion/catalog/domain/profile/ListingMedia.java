package com.studentunion.catalog.domain.profile;

import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.domain.CatalogValues;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.PublicMediaUrl;

/**
 * 档案的公开或会员媒体。审核凭证需独立私存，不能进入具有浏览读取能力的聚合。
 *
 * @param id 档案下这项媒体资源的稳定标识
 * @param accessLevel 图库的可见范围，仅接纳公开媒体或受保护的会员实拍
 * @param mediaType 媒体业务类别，区分图片与视频
 * @param url 公开原件地址，会员实拍为空，由私有文件存储定位
 * @param thumbnailUrl 公开缩略图地址，会员实拍或未提供公开缩略图时为空
 * @param sortOrder 媒体的非负展示顺序，数值越小越靠前
 * @param privateThumbnail 会员实拍在私有存储中是否有独立缩略图文件
 */
@Table("listing_media")
public record ListingMedia(
        @Id UUID id,
        AccessLevel accessLevel,
        MediaType mediaType,
        @Nullable String url,
        @Nullable String thumbnailUrl,
        int sortOrder,
        boolean privateThumbnail) {

    /**
     * @throws IllegalArgumentException 访问级别属于私有审核、链接不安全或排序有误
     */
    public ListingMedia {
        Objects.requireNonNull(id, "媒体标识");
        Objects.requireNonNull(accessLevel, "媒体访问级别");
        Objects.requireNonNull(mediaType, "媒体类型");
        if (accessLevel != AccessLevel.PUBLIC && accessLevel != AccessLevel.MEMBER_ONLY) {
            throw new IllegalArgumentException("档案图集仅接纳公开及会员媒体");
        }
        if (accessLevel == AccessLevel.PUBLIC && (url == null || privateThumbnail)) {
            throw new IllegalArgumentException("公开媒体须使用公开来源");
        }
        if (accessLevel == AccessLevel.MEMBER_ONLY && (url != null || thumbnailUrl != null)) {
            throw new IllegalArgumentException("会员实拍只接受私有文件");
        }
        url = PublicMediaUrl.optional(url);
        thumbnailUrl = PublicMediaUrl.optional(thumbnailUrl);
        CatalogValues.order(sortOrder);
    }

    /** 复制同一素材的展示位置，保留标识、访问边界和缩略图属性。 */
    public ListingMedia withSortOrder(int order) {
        return new ListingMedia(id, accessLevel, mediaType, url, thumbnailUrl, order, privateThumbnail);
    }
}
