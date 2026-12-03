package com.studentunion.catalog.web.admin.listing;

import java.util.UUID;

import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.application.admin.listing.ListingAdministration;
import com.studentunion.catalog.application.admin.listing.view.ListingChangeResult;
import com.studentunion.catalog.web.admin.listing.state.ListingAliasRequest;
import com.studentunion.catalog.web.admin.listing.state.ListingAvailabilityRequest;
import com.studentunion.catalog.web.admin.listing.state.ListingRenameRequest;
import com.studentunion.catalog.web.admin.listing.state.ListingVersionRequest;
import com.studentunion.catalog.web.admin.listing.state.ListingWithdrawalRequest;
import com.studentunion.shared.security.CurrentUserResolver;

@RestController
@RequestMapping("/api/v1/admin/listings/{listingId}")
class ListingOperationsController {
    private final ListingAdministration listings;
    private final CurrentUserResolver actors;

    ListingOperationsController(ListingAdministration listings, CurrentUserResolver actors) {
        this.listings = listings;
        this.actors = actors;
    }

    @PatchMapping("/availability")
    ListingChangeResult availability(@PathVariable UUID listingId,
            @RequestParam(required = false) @Nullable String cityCode,
            @Valid @RequestBody ListingAvailabilityRequest request) {
        return listings.availability(listingId, request.expectedVersion(), request.availabilityStatus(),
                ListingCityParameter.resolve(cityCode, request.cityCode()), actors.resolve());
    }

    @PostMapping("/rename")
    ListingChangeResult rename(@PathVariable UUID listingId,
            @RequestParam(required = false) @Nullable String cityCode,
            @Valid @RequestBody ListingRenameRequest request) {
        return listings.rename(listingId, request.expectedVersion(), request.newDisplayCode(),
                ListingCityParameter.resolve(cityCode, request.cityCode()), actors.resolve());
    }

    @PostMapping("/aliases")
    ListingChangeResult addAlias(@PathVariable UUID listingId,
            @RequestParam(required = false) @Nullable String cityCode,
            @Valid @RequestBody ListingAliasRequest request) {
        return listings.addAlias(listingId, request.expectedVersion(), request.aliasCode(),
                ListingCityParameter.resolve(cityCode, request.cityCode()), actors.resolve());
    }

    @DeleteMapping("/aliases/{aliasCode}")
    ListingChangeResult removeAlias(@PathVariable UUID listingId, @PathVariable String aliasCode,
            @RequestParam @PositiveOrZero long expectedVersion,
            @RequestParam(required = false) @Nullable String cityCode) {
        return listings.removeAlias(listingId, expectedVersion, aliasCode,
                ListingCityParameter.resolve(cityCode, null), actors.resolve());
    }

    @PostMapping("/publish")
    ListingChangeResult publish(@PathVariable UUID listingId,
            @RequestParam(required = false) @Nullable String cityCode,
            @Valid @RequestBody ListingVersionRequest request) {
        return listings.publish(listingId, request.expectedVersion(),
                ListingCityParameter.resolve(cityCode, request.cityCode()), actors.resolve());
    }

    @PostMapping("/unpublish")
    ListingChangeResult unpublish(@PathVariable UUID listingId,
            @RequestParam(required = false) @Nullable String cityCode,
            @Valid @RequestBody ListingWithdrawalRequest request) {
        return listings.unpublish(listingId, request.expectedVersion(), request.reason(),
                ListingCityParameter.resolve(cityCode, request.cityCode()), actors.resolve());
    }
}
