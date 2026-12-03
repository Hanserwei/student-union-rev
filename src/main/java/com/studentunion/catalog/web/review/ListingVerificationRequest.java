package com.studentunion.catalog.web.review;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.listing.ReviewFindings;

/** 所有核验项均须明确作答，任一否定结论由领域拒绝核验。 */
record ListingVerificationRequest(@NotNull Boolean adultVerified, @NotNull Boolean contentLawful,
        @NotNull Boolean publicationAuthorized, @NotNull @PositiveOrZero Long expectedVersion, @Nullable String note) {

    ReviewFindings findings() {
        return new ReviewFindings(adultVerified, contentLawful, publicationAuthorized);
    }
}
