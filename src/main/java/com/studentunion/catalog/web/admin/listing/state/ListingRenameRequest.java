package com.studentunion.catalog.web.admin.listing.state;

import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.NotBlank;

/** 新编号必须能安全用作公开路径段。 */
public record ListingRenameRequest(@NotBlank String newDisplayCode, @NotNull @PositiveOrZero Long expectedVersion, @Nullable String cityCode) {
}
