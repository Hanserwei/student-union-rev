package com.studentunion.catalog.web.admin.listing.input;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.profile.ContactChannel;
import com.studentunion.catalog.domain.profile.ListingContact;

/**
 * 对外联系方式保留领域既有的 HTTPS 与可用状态约束。
 *
 * @param channel 联系入口采用的渠道类别，用于选择对应的展示方式
 * @param displayLabel 向访客展示的入口名称，停用时也可显示
 * @param externalUrl 获准公开的 HTTPS 联系链接，渠道停用时为空
 * @param available 该渠道是否提供可打开的公开联系入口
 * @param sortOrder 联系入口的非负展示顺序，数值越小越靠前
 */
public record ContactInput(
        @NotNull ContactChannel channel,
        @NotBlank String displayLabel,
        @Nullable String externalUrl,
        boolean available,
        int sortOrder) {

    ListingContact toContact() {
        return new ListingContact(UUID.randomUUID(), channel, displayLabel, externalUrl, available, sortOrder);
    }
}
