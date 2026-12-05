package com.studentunion.catalog.web.admin.listing.input;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.profile.ListingOffer;

/**
 * 运营报价仅接受业务字段，新子记录标识由服务端生成。
 *
 * @param label 展示给访客的报价档位名称
 * @param priceAmount 该档按原币种整单位计价的正整数金额
 * @param currency 报价的 ISO 4217 币种代码，省略时按 CNY 计价
 * @param serviceCount 该报价包含的服务次数，必须为正整数
 * @param durationMinutes 该档约定的时长，以正整数分钟计，未规定时为空
 * @param sortOrder 报价档位的非负展示顺序，数值越小越靠前
 */
public record OfferInput(
        @NotBlank String label,
        int priceAmount,
        @Nullable String currency,
        int serviceCount,
        @Nullable Integer durationMinutes,
        int sortOrder) {

    ListingOffer toOffer() {
        return new ListingOffer(UUID.randomUUID(), label, priceAmount, currency == null ? "CNY" : currency,
                serviceCount, durationMinutes, sortOrder);
    }
}
