package com.studentunion.catalog.application.detail;

import java.util.Objects;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/** 仅投影获准公开的联系入口；禁用的入口不携带外链。 */
public record ContactResponse(String channel, String displayLabel, @Nullable String externalUrl,
        boolean available, int sortOrder) {

    /** 再次验证读库数据，并强制禁用入口移除目标地址。 */
    public ContactResponse {
        if (available) {
            externalUrl = new ExternalUrl(Objects.requireNonNull(externalUrl, "启用的入口须具有外链")).value();
        } else {
            externalUrl = null;
        }
    }
}
