package com.studentunion.catalog.application.detail;

import java.util.Objects;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/**
 * 仅投影获准公开的联系入口；禁用的入口不携带外链。
 *
 * @param channel 联系入口采用的渠道类别，用于选择对应的展示方式
 * @param displayLabel 向访客展示的入口名称，停用时也可显示
 * @param externalUrl 获准公开的 HTTPS 联系链接，渠道停用时为空
 * @param available 该渠道是否提供可打开的公开联系入口
 * @param sortOrder 联系入口的非负展示顺序，数值越小越靠前
 */
public record ContactResponse(
        String channel,
        String displayLabel,
        @Nullable String externalUrl,
        boolean available,
        int sortOrder) {

    /** 再次验证读库数据，并强制禁用入口移除目标地址。 */
    public ContactResponse {
        if (available) {
            externalUrl = new ExternalUrl(Objects.requireNonNull(externalUrl, "启用的入口须具有外链")).value();
        } else {
            externalUrl = null;
        }
    }
}
