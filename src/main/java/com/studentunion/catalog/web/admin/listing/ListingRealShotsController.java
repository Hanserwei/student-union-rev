package com.studentunion.catalog.web.admin.listing;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.studentunion.catalog.application.admin.listing.ListingRealShots;
import com.studentunion.catalog.application.admin.listing.RealShotUpload;
import com.studentunion.catalog.application.admin.listing.view.ListingChangeResult;
import com.studentunion.catalog.application.admin.listing.view.RealShotCreated;
import com.studentunion.shared.security.CurrentUserResolver;

@RestController
@RequestMapping("/api/v1/admin/listings/{listingId}/real-shots")
class ListingRealShotsController {
    private final ListingRealShots shots;
    private final CurrentUserResolver actors;

    ListingRealShotsController(ListingRealShots shots, CurrentUserResolver actors) {
        this.shots = shots;
        this.actors = actors;
    }

    @PatchMapping("/order")
    ListingChangeResult reorderListingRealShots(@PathVariable UUID listingId, @RequestParam @Nullable String cityCode,
            @Valid @RequestBody RealShotOrderRequest request) {
        return shots.reorder(listingId, request.expectedVersion(), request.orderedMediaIds(),
                ListingCityParameter.resolve(cityCode, request.cityCode()), actors.resolve());
    }

    @Operation(operationId = "uploadListingRealShot")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    RealShotCreated upload(@PathVariable UUID listingId, @RequestPart MultipartFile file,
            @RequestPart @Nullable MultipartFile thumbnail,
            @RequestParam com.studentunion.catalog.domain.profile.MediaType mediaType,
            @RequestParam(required = false) @Nullable @PositiveOrZero Integer sortOrder,
            @RequestParam @PositiveOrZero long expectedVersion,
            @RequestParam @Nullable String cityCode)
            throws IOException {
        try (InputStream original = file.getInputStream();
                InputStream preview = thumbnail == null ? null : thumbnail.getInputStream()) {
            return shots.attach(listingId, expectedVersion, new RealShotUpload(mediaType, sortOrder, original, preview),
                    ListingCityParameter.resolve(cityCode, null), actors.resolve());
        }
    }

    @Operation(operationId = "removeListingRealShot")
    @DeleteMapping("/{mediaId}")
    ListingChangeResult remove(@PathVariable UUID listingId, @PathVariable UUID mediaId,
            @RequestParam @PositiveOrZero long expectedVersion,
            @RequestParam @Nullable String cityCode) {
        return shots.remove(listingId, expectedVersion, mediaId, ListingCityParameter.resolve(cityCode, null),
                actors.resolve());
    }

    @Operation(operationId = "batchDeleteListingRealShots", summary = "按档案版本原子删除所选会员实拍")
    @PostMapping("/batch-delete")
    ListingChangeResult removeBatch(@PathVariable UUID listingId,
            @Valid @RequestBody RealShotBatchDeleteRequest request) {
        return shots.removeBatch(listingId, request.expectedVersion(), request.mediaIds(),
                ListingCityParameter.resolve(null, request.cityCode()), actors.resolve());
    }
}
