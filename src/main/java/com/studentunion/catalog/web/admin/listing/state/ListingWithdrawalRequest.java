package com.studentunion.catalog.web.admin.listing.state;

import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.NotBlank;

/** 主动下架保留原因及核验结论。 */
public record ListingWithdrawalRequest(@NotBlank String reason, @NotNull @PositiveOrZero Long expectedVersion, @Nullable String cityCode) {
}
