package com.studentunion.catalog.web.review;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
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
import com.studentunion.catalog.application.review.ListingReviewPreviews;
import com.studentunion.catalog.application.review.ListingReviews;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaFile;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.PageParameters;
import com.studentunion.shared.web.city.CityContextHolder;
import com.studentunion.shared.web.city.CityContextResolver;

@RestController
@RequestMapping("/api/v1/review")
class ListingReviewController {
    private static final String SHOT_PATH = "/listings/{listingId}/real-shots/{mediaId}/{variant:original|thumbnail}";
    private static final String PREVIEW_HELP = "审核范围取自路径。原生图片和视频请求可直接携带会话 Cookie，并使用 Range 读取视频片段。";

    private final ListingReviews reviews;
    private final ListingReviewPreviews previews;
    private final CurrentUserResolver actors;

    ListingReviewController(ListingReviews reviews, ListingReviewPreviews previews, CurrentUserResolver actors) {
        this.reviews = reviews;
        this.previews = previews;
        this.actors = actors;
    }

    @GetMapping("/listings")
    PageResult<AdminListingRow> queue(@RequestParam(defaultValue = "PENDING") ComplianceStatus complianceStatus,
            @RequestParam @Nullable PublishStatus publishStatus,
            @RequestParam @Nullable String q, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return reviews.queue(actors.resolve(), CityContextHolder.requireCurrentCity(), complianceStatus, publishStatus,
                q, PageParameters.of(page, size));
    }

    @Operation(operationId = "getListingReviewStats")
    @GetMapping("/listings/stats")
    ListingReviewStats stats() {
        return reviews.stats(actors.resolve(), CityContextHolder.requireCurrentCity());
    }

    @GetMapping("/listings/{listingId}")
    AdminListingDetail reviewListingDetail(@PathVariable UUID listingId) {
        return reviews.detail(actors.resolve(), CityContextHolder.requireCurrentCity(), listingId);
    }

    @GetMapping(value = SHOT_PATH, produces = {
            "image/jpeg", "image/png", "image/webp", "image/gif", "video/mp4", "video/webm"})
    ResponseEntity<Resource> preview(@PathVariable UUID listingId, @PathVariable UUID mediaId,
            @Parameter(schema = @Schema(allowableValues = {"original", "thumbnail"})) @PathVariable String variant) {
        return previewFile(CityContextHolder.requireCurrentCity(), listingId, mediaId, variant);
    }

    @Operation(operationId = "previewReviewListingMediaByCity", summary = "按路径城市预览审核实拍", description = PREVIEW_HELP)
    @GetMapping(value = "/cities/{cityCode}" + SHOT_PATH, produces = {
            "image/jpeg", "image/png", "image/webp", "image/gif", "video/mp4", "video/webm"})
    ResponseEntity<Resource> previewByCity(@PathVariable String cityCode, @PathVariable UUID listingId,
            @PathVariable UUID mediaId,
            @Parameter(schema = @Schema(allowableValues = {"original", "thumbnail"})) @PathVariable String variant) {
        return previewFile(CityContextResolver.fromPath(cityCode), listingId, mediaId, variant);
    }

    private ResponseEntity<Resource> previewFile(CityCode city, UUID listingId, UUID mediaId, String variant) {
        MemberMediaFile file = previews.read(actors.resolve(), city, listingId, mediaId, variant.equals("thumbnail"));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(file.contentType())
                .body(file.resource());
    }

    @Operation(description = "对当前版本确认内容合法且已获发布授权。核验通过后，管理员仍须单独发布档案。")
    @PostMapping("/listings/{listingId}/verify")
    ListingChangeResult verify(@PathVariable UUID listingId, @Valid @RequestBody ListingVerificationRequest request) {
        return reviews.verify(actors.resolve(), CityContextHolder.requireCurrentCity(), listingId,
                request.expectedVersion(), request.findings(), request.note());
    }

    @Operation(operationId = "revokeListingVerification")
    @PostMapping("/listings/{listingId}/revoke")
    ListingChangeResult revoke(@PathVariable UUID listingId, @Valid @RequestBody ListingRevocationRequest request) {
        return reviews.revoke(actors.resolve(), CityContextHolder.requireCurrentCity(), listingId,
                request.expectedVersion(), request.reason());
    }
}
