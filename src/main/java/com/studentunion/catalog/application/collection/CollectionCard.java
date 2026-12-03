package com.studentunion.catalog.application.collection;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/** 当前城市已发布专区及规则与人工选入去重后的公开档案数。 */
public record CollectionCard(String slug, String title, String description, @Nullable String coverUrl, int sortOrder,
        long matchingCount) {

    /** 专区可缺省封面，存在封面时只接受安全 HTTPS 链接。 */
    public CollectionCard {
        if (coverUrl != null) {
            coverUrl = new ExternalUrl(coverUrl).value();
        }
    }
}
