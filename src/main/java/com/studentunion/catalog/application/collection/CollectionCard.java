package com.studentunion.catalog.application.collection;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/**
 * 当前城市已发布专区及规则与人工选入去重后的公开档案数。
 *
 * @param slug 所属城市内唯一的专区路径段，供公开详情导航
 * @param title 面向访客展示的专区标题
 * @param description 专区入口及详情中展示的专题说明
 * @param coverUrl 专区封面的公开 HTTPS 地址，未配置时为空
 * @param sortOrder 专区入口的非负展示顺序，数值越小越靠前
 * @param matchingCount 规则和手工选入合并去重后，当前可公开浏览的档案数量
 */
public record CollectionCard(
        String slug,
        String title,
        String description,
        @Nullable String coverUrl,
        int sortOrder,
        long matchingCount) {

    /** 专区可缺省封面，存在封面时只接受安全 HTTPS 链接。 */
    public CollectionCard {
        if (coverUrl != null) {
            coverUrl = new ExternalUrl(coverUrl).value();
        }
    }
}
