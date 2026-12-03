package com.studentunion.catalog.web.review;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.application.admin.listing.view.AdminListingDetail;
import com.studentunion.catalog.application.admin.listing.view.AdminListingRow;
import com.studentunion.catalog.application.admin.listing.view.ListingChangeResult;
import com.studentunion.catalog.application.admin.listing.view.ListingReviewStats;
import com.studentunion.catalog.application.review.ListingReviews;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaFile;
import com.studentunion.shared.web.PageParameters;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.city.CityContextHolder;

@RestController
@RequestMapping("/api/v1/review/listings")
class ListingReviewController {
    private final ListingReviews reviews;
    private final CurrentUserResolver actors;

    ListingReviewController(ListingReviews reviews, CurrentUserResolver actors) {
        this.reviews = reviews;
        this.actors = actors;
    }

    @GetMapping
    PageResult<AdminListingRow> queue(@RequestParam(defaultValue = "PENDING") ComplianceStatus complianceStatus,
            @RequestParam(required = false) @Nullable PublishStatus publishStatus,
            @RequestParam(required = false) @Nullable String q, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return reviews.queue(actors.resolve(), CityContextHolder.requireCurrentCity(), complianceStatus, publishStatus,
                q, PageParameters.of(page, size));
    }

    @GetMapping("/stats")
    ListingReviewStats stats() {
        return reviews.stats(actors.resolve(), CityContextHolder.requireCurrentCity());
    }

    @GetMapping("/{listingId}")
    AdminListingDetail reviewListingDetail(@PathVariable UUID listingId) {
        return reviews.detail(actors.resolve(), CityContextHolder.requireCurrentCity(), listingId);
    }

    @GetMapping(value = "/{listingId}/real-shots/{mediaId}/{variant:original|thumbnail}",
            produces = {"image/jpeg", "image/png", "image/webp", "image/gif", "video/mp4", "video/webm"})
    ResponseEntity<Resource> preview(@PathVariable UUID listingId, @PathVariable UUID mediaId,
            @Parameter(schema = @Schema(allowableValues = {"original", "thumbnail"})) @PathVariable String variant) {
        MemberMediaFile file = reviews.preview(actors.resolve(), CityContextHolder.requireCurrentCity(), listingId,
                mediaId, variant.equals("thumbnail"));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(file.contentType()).body(file.resource());
    }

    @PostMapping("/{listingId}/verify")
    ListingChangeResult verify(@PathVariable UUID listingId, @Valid @RequestBody ListingVerificationRequest request) {
        return reviews.verify(actors.resolve(), CityContextHolder.requireCurrentCity(), listingId,
                request.expectedVersion(), request.findings(), request.note());
    }

    @PostMapping("/{listingId}/revoke")
    ListingChangeResult revoke(@PathVariable UUID listingId, @Valid @RequestBody ListingRevocationRequest request) {
        return reviews.revoke(actors.resolve(), CityContextHolder.requireCurrentCity(), listingId,
                request.expectedVersion(), request.reason());
    }
}
