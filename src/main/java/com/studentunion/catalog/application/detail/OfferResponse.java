package com.studentunion.catalog.application.detail;

import org.jspecify.annotations.Nullable;

/** 已审核的分档费用；时长可缺省。 */
public record OfferResponse(String label, int priceAmount, String currency, int serviceCount,
        @Nullable Integer durationMinutes, int sortOrder) {
}
