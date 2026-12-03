package com.studentunion.catalog.web.admin.listing.state;

import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.PositiveOrZero;

/** 发布针对运营最后查看的档案版本。 */
public record ListingVersionRequest(@NotNull @PositiveOrZero Long expectedVersion, @Nullable String cityCode) {
}
