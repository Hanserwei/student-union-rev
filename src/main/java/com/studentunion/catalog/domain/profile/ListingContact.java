package com.studentunion.catalog.domain.profile;

import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.domain.CatalogValues;

/**
 * 经授权发布的渠道链接。没有公开入口时显示禁用状态，避免携带失效或内部联络信息。
 *
 * @param id 档案下这条公开联系入口的标识
 * @param channel 联系入口采用的渠道类别，用于选择对应的展示方式
 * @param displayLabel 向访客展示的入口名称，停用时也可显示
 * @param externalUrl 获准公开的 HTTPS 联系链接，渠道停用时为空
 * @param available 该渠道是否提供可打开的公开联系入口
 * @param sortOrder 联系入口的非负展示顺序，数值越小越靠前
 */
@Table("listing_contact")
public record ListingContact(
        @Id UUID id,
        ContactChannel channel,
        String displayLabel,
        @Nullable String externalUrl,
        boolean available,
        int sortOrder) {

    /**
     * @throws IllegalArgumentException 链接不安全、缺失状态不一致或排序有误
     */
    public ListingContact {
        Objects.requireNonNull(id, "联络入口标识");
        Objects.requireNonNull(channel, "联络渠道");
        CatalogValues.required(displayLabel, "入口名称");
        externalUrl = CatalogValues.optionalUrl(externalUrl);
        if (available != (externalUrl != null)) {
            throw new IllegalArgumentException("可用联络入口必须提供公开链接，禁用时需要移除链接");
        }
        CatalogValues.order(sortOrder);
    }
}
