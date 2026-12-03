package com.studentunion.catalog.application.detail;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.application.browse.TagSummary;
import com.studentunion.region.DistrictSummary;

/** 匿名档案详情仅含公开轮播；会员实拍只提供数量。 */
public record ListingDetailResponse(UUID id, String displayCode, String stageName, DistrictSummary district,
        String landmark, AvailabilityStatus availabilityStatus, boolean verifiedBadge, String profileSummary,
        int age, String serviceDescription, @Nullable Integer minPriceAmount, Instant publishedAt, List<TagSummary> tags,
        List<OfferResponse> offers, List<ContactResponse> contacts, List<ListingMediaResponse> media, long realShotCount,
        @Nullable Integer heightCm, @Nullable String weightDescription, @Nullable String cupDescription,
        @Nullable LocalDate publicVerifiedOn) {
}
