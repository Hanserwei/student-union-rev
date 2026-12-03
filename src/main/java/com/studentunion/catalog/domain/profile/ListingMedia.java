package com.studentunion.catalog.domain.profile;

import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.domain.CatalogValues;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.ExternalUrl;

/** 档案的公开或会员媒体。审核凭证需独立私存，不能进入具有浏览读取能力的聚合。 */
@Table("listing_media")
public record ListingMedia(@Id UUID id, AccessLevel accessLevel, MediaType mediaType, String url,
        @Nullable String thumbnailUrl, int sortOrder) {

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
        url = new ExternalUrl(url).value();
        thumbnailUrl = CatalogValues.optionalUrl(thumbnailUrl);
        CatalogValues.order(sortOrder);
    }
}
