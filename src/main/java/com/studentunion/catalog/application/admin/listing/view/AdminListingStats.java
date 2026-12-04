package com.studentunion.catalog.application.admin.listing.view;

/** 工作台按发布、合规与营业三个独立维度汇总档案，已发布专区单独计数。 */
public record AdminListingStats(long totalListings, long publishedListings, long draftListings,
        long unpublishedListings, long pendingComplianceListings, long revokedListings, long openAvailabilityListings,
        long publishedCollections) {}
