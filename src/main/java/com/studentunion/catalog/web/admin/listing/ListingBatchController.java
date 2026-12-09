package com.studentunion.catalog.web.admin.listing;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.application.admin.listing.ListingAdministration;
import com.studentunion.catalog.application.admin.listing.ListingDeletion;
import com.studentunion.catalog.web.admin.CatalogBatchReasonRequest;
import com.studentunion.catalog.web.admin.CatalogBatchScopeRequest;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.CurrentUserResolver;

/** 每份档案沿用单条运营用例的核验、版本、审计和文件生命周期。 */
@RestController
@RequestMapping("/api/v1/admin/listings")
class ListingBatchController {
    private final BatchExecutionSupport batches;
    private final ListingAdministration listings;
    private final ListingDeletion deletion;
    private final CurrentUserResolver actors;

    ListingBatchController(BatchExecutionSupport batches, ListingAdministration listings, ListingDeletion deletion,
            CurrentUserResolver actors) {
        this.batches = batches;
        this.listings = listings;
        this.deletion = deletion;
        this.actors = actors;
    }

    @PostMapping("/batch-publish")
    @Operation(operationId = "batchPublishAdminListings", summary = "批量发布通过合规核验的档案")
    BatchOperationResult publish(@Valid @RequestBody CatalogBatchScopeRequest request) {
        CityCode city = ListingCityParameter.resolve(null, request.cityCode());
        CurrentUser actor = actors.resolve();
        return batches.execute(request.items(), (id, version) -> listings.publish(id, version, city, actor).version());
    }

    @PostMapping("/batch-unpublish")
    @Operation(operationId = "batchUnpublishAdminListings", summary = "按运营理由批量下架档案")
    BatchOperationResult unpublish(@Valid @RequestBody CatalogBatchReasonRequest request) {
        CityCode city = request.city();
        CurrentUser actor = actors.resolve();
        return batches.execute(request.items(), (id, version) ->
                listings.unpublish(id, version, request.reason(), city, actor).version());
    }

    @PostMapping("/batch-availability")
    @Operation(operationId = "batchChangeAdminListingAvailability", summary = "批量调整档案营业状态")
    BatchOperationResult availability(@Valid @RequestBody ListingBatchAvailabilityRequest request) {
        CityCode city = ListingCityParameter.resolve(null, request.cityCode());
        CurrentUser actor = actors.resolve();
        return batches.execute(request.items(), (id, version) ->
                listings.availability(id, version, request.availabilityStatus(), city, actor).version());
    }

    @PostMapping("/batch-delete")
    @Operation(operationId = "batchDeleteAdminListings", summary = "批量删除无报告引用的草稿或下架档案")
    BatchOperationResult delete(@Valid @RequestBody CatalogBatchReasonRequest request) {
        CityCode city = request.city();
        CurrentUser actor = actors.resolve();
        return batches.delete(request.items(), (id, version) -> deletion.delete(id, version, city, request.reason(), actor));
    }
}
