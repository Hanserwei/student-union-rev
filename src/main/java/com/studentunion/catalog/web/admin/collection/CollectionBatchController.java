package com.studentunion.catalog.web.admin.collection;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.application.admin.collection.CollectionAdministration;
import com.studentunion.catalog.web.admin.CatalogBatchReasonRequest;
import com.studentunion.catalog.web.admin.CatalogBatchScopeRequest;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.CurrentUserResolver;

/** 专区按各自聚合版本提交，某个专区的发布状态或城市冲突仅影响该项。 */
@RestController
@RequestMapping("/api/v1/admin/collections")
class CollectionBatchController {
    private final BatchExecutionSupport batches;
    private final CollectionAdministration collections;
    private final CurrentUserResolver actors;

    CollectionBatchController(BatchExecutionSupport batches, CollectionAdministration collections, CurrentUserResolver actors) {
        this.batches = batches;
        this.collections = collections;
        this.actors = actors;
    }

    @PostMapping("/batch-publish")
    @Operation(operationId = "batchPublishAdminCollections", summary = "批量发布专区")
    BatchOperationResult publish(@Valid @RequestBody CatalogBatchScopeRequest request) {
        return setPublished(request, true);
    }

    @PostMapping("/batch-unpublish")
    @Operation(operationId = "batchUnpublishAdminCollections", summary = "批量下架专区")
    BatchOperationResult unpublish(@Valid @RequestBody CatalogBatchScopeRequest request) {
        return setPublished(request, false);
    }

    private BatchOperationResult setPublished(CatalogBatchScopeRequest request, boolean published) {
        CurrentUser actor = actors.resolve();
        return batches.execute(request.items(), (id, version) ->
                collections.setPublished(id, version, published, request.cityCode(), actor).version());
    }

    @PostMapping("/batch-delete")
    @Operation(operationId = "batchDeleteAdminCollections", summary = "批量删除草稿或已下架专区")
    BatchOperationResult delete(@Valid @RequestBody CatalogBatchReasonRequest request) {
        CityCode city = request.city();
        CurrentUser actor = actors.resolve();
        return batches.delete(request.items(), (id, version) -> collections.delete(id, version, city, request.reason(), actor));
    }
}
