package com.studentunion.catalog.web.admin.listing.state;

import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.PositiveOrZero;

import com.studentunion.catalog.AvailabilityStatus;

/** 快捷开停业保留当前版本的核验资格。 */
public record ListingAvailabilityRequest(@NotNull AvailabilityStatus availabilityStatus, @NotNull @PositiveOrZero Long expectedVersion, @Nullable String cityCode) {
}
