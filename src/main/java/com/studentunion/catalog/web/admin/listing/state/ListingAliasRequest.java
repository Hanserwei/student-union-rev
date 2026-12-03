package com.studentunion.catalog.web.admin.listing.state;

import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.NotBlank;

/** 为历史链接登记单段别名。 */
public record ListingAliasRequest(@NotBlank String aliasCode, @NotNull @PositiveOrZero Long expectedVersion, @Nullable String cityCode) {
}
