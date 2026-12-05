package com.studentunion.catalog.application.detail;

import org.jspecify.annotations.Nullable;

/**
 * 已审核的分档费用；时长可缺省。
 *
 * @param label 展示给访客的报价档位名称
 * @param priceAmount 该档按原币种整单位计价的正整数金额
 * @param currency 该报价档位采用的 ISO 4217 币种代码
 * @param serviceCount 该报价包含的服务次数，必须为正整数
 * @param durationMinutes 该档约定的时长，以正整数分钟计，未规定时为空
 * @param sortOrder 报价档位的非负展示顺序，数值越小越靠前
 */
public record OfferResponse(
        String label,
        int priceAmount,
        String currency,
        int serviceCount,
        @Nullable Integer durationMinutes,
        int sortOrder) {
}
