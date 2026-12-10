package com.studentunion.catalog.web.admin.listing;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.application.admin.listing.ListingAdministration;
import com.studentunion.catalog.application.admin.listing.ListingDeletion;
import com.studentunion.catalog.application.admin.listing.view.AdminListingDetail;
import com.studentunion.catalog.application.admin.listing.view.AdminListingFilter;
import com.studentunion.catalog.application.admin.listing.view.AdminListingRow;
import com.studentunion.catalog.application.admin.listing.view.AdminListingStats;
import com.studentunion.catalog.application.admin.listing.view.ListingChangeResult;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.web.admin.CatalogDeletionRequest;
import com.studentunion.catalog.web.admin.listing.input.ListingDraftRequest;
import com.studentunion.catalog.web.admin.listing.input.ListingUpdateRequest;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.PageParameters;

@RestController
@RequestMapping("/api/v1/admin/listings")
class AdminListingsController {
    private final ListingAdministration listings;
    private final CurrentUserResolver actors;
    private final ListingDeletion deletion;

    AdminListingsController(ListingAdministration listings, CurrentUserResolver actors, ListingDeletion deletion) {
        this.listings = listings;
        this.actors = actors;
        this.deletion = deletion;
    }

    @GetMapping
    PageResult<AdminListingRow> searchAdminListings(@RequestParam @Nullable String cityCode,
            @RequestParam @Nullable UUID districtId,
            @RequestParam @Nullable PublishStatus publishStatus,
            @RequestParam @Nullable ComplianceStatus complianceStatus,
            @RequestParam @Nullable AvailabilityStatus availabilityStatus,
            @RequestParam @Nullable String q, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return listings.search(new AdminListingFilter(cityCode == null ? null : new CityCode(cityCode), districtId,
                publishStatus, complianceStatus, availabilityStatus, q), PageParameters.of(page, size));
    }

    @GetMapping("/{listingId}")
    AdminListingDetail adminListingDetail(@PathVariable UUID listingId,
            @RequestParam @Nullable String cityCode) {
        return listings.detail(listingId, ListingCityParameter.resolve(cityCode, null));
    }

    @GetMapping("/stats")
    AdminListingStats adminListingStats(
            @Parameter(description = "显式城市代码，省略时汇总全站，合法但无匹配项时各项为零。") @RequestParam @Nullable String cityCode) {
        return listings.stats(ListingCityParameter.resolve(cityCode, null));
    }

    @Operation(operationId = "createAdminListing")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ListingChangeResult create(@RequestParam @Nullable String cityCode,
            @Valid @RequestBody ListingDraftRequest request) {
        ListingCityParameter.requireConsistent(cityCode, request.cityCode());
        return listings.create(request.displayCode(), request.revision(), actors.resolve());
    }

    @PutMapping("/{listingId}")
    ListingChangeResult revise(@PathVariable UUID listingId,
            @RequestParam @Nullable String cityCode,
            @Valid @RequestBody ListingUpdateRequest request) {
        ListingCityParameter.requireConsistent(cityCode, request.cityCode());
        return listings.update(listingId, request.expectedVersion(), request.revision(), actors.resolve());
    }

    @DeleteMapping("/{listingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAdminListing(@PathVariable UUID listingId, @RequestParam @Nullable String cityCode,
            @Valid @RequestBody CatalogDeletionRequest request) {
        deletion.delete(listingId, request.expectedVersion(),
                ListingCityParameter.resolve(cityCode, request.cityCode()),
                request.reason(), actors.resolve());
    }
}
