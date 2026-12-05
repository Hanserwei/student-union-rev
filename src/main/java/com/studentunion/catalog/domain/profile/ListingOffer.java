package com.studentunion.catalog.domain.profile;

import java.util.Currency;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.domain.CatalogValues;

/**
 * 保留原币种整数金额的报价档位。人民币档位可参与列表起步价排序，其他币种供详情展示。
 *
 * @param id 档案中该报价档位的标识
 * @param label 展示给访客的报价档位名称
 * @param priceAmount 该档按原币种整单位计价的正整数金额
 * @param currency 该报价档位采用的 ISO 4217 币种代码
 * @param serviceCount 该报价包含的服务次数，必须为正整数
 * @param durationMinutes 该档约定的时长，以正整数分钟计，未规定时为空
 * @param sortOrder 报价档位的非负展示顺序，数值越小越靠前
 */
@Table("listing_offer")
public record ListingOffer(
        @Id UUID id,
        String label,
        int priceAmount,
        String currency,
        int serviceCount,
        @Nullable Integer durationMinutes,
        int sortOrder) {

    /**
     * @throws IllegalArgumentException 金额、次数、时长、币种或排序不符合报价约束
     */
    public ListingOffer {
        Objects.requireNonNull(id, "报价标识");
        CatalogValues.required(label, "报价说明");
        if (priceAmount <= 0 || serviceCount <= 0 || (durationMinutes != null && durationMinutes <= 0)) {
            throw new IllegalArgumentException("金额、次数与已指定的时长必须为正整数");
        }
        Currency.getInstance(Objects.requireNonNull(currency, "ISO 4217 币种"));
        CatalogValues.order(sortOrder);
    }

    /** 只有人民币金额可直接写入车库排序索引，外币保留在报价详情中。 */
    public boolean pricedInYuan() {
        return "CNY".equals(currency);
    }
}
