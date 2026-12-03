package com.studentunion.catalog.web.review;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** 撤销合规资格必须提交查阅的版本并留下原因。 */
record ListingRevocationRequest(@NotBlank String reason, @NotNull @PositiveOrZero Long expectedVersion) {
}
