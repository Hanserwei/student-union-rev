package com.studentunion.catalog.web.admin.listing.input;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.profile.ListingOffer;

/** 运营报价仅接受业务字段，新子记录标识由服务端生成。 */
public record OfferInput(@NotBlank String label, int priceAmount, @Nullable String currency, int serviceCount,
        @Nullable Integer durationMinutes, int sortOrder) {

    ListingOffer toOffer() {
        return new ListingOffer(UUID.randomUUID(), label, priceAmount, currency == null ? "CNY" : currency,
                serviceCount, durationMinutes, sortOrder);
    }
}
