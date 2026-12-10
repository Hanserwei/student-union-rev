package com.studentunion.catalog.web.admin.collection;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.application.admin.collection.AdminCollectionDetail;
import com.studentunion.catalog.application.admin.collection.AdminCollectionRow;
import com.studentunion.catalog.application.admin.collection.CollectionAdministration;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.web.admin.CatalogDeletionRequest;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.PageParameters;

@RestController
@RequestMapping("/api/v1/admin/collections")
class AdminCollectionsController {
    private final CollectionAdministration collections;
    private final CurrentUserResolver actors;

    AdminCollectionsController(CollectionAdministration collections, CurrentUserResolver actors) {
        this.collections = collections;
        this.actors = actors;
    }

    @PatchMapping("/order")
    List<AdminCollectionRow> reorderAdminCollections(@Valid @RequestBody CollectionOrderRequest request) {
        return collections.reorder(new CityCode(request.cityCode()), request.items(), actors.resolve());
    }

    @Operation(operationId = "listAdminCollections")
    @GetMapping
    PageResult<AdminCollectionRow> list(@RequestParam @Nullable String cityCode,
            @RequestParam @Nullable PublishStatus publishStatus, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return collections.list(cityCode == null ? null : new CityCode(cityCode), publishStatus,
                PageParameters.of(page, size));
    }

    @GetMapping("/{collectionId}")
    AdminCollectionDetail adminCollectionDetail(@PathVariable UUID collectionId) {
        return collections.detail(collectionId);
    }

    @Operation(operationId = "createAdminCollection")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    AdminCollectionDetail create(@Valid @RequestBody CreateCollectionRequest request) {
        return collections.create(request.revision(), request.expectedVersion(), actors.resolve());
    }

    @PutMapping("/{collectionId}")
    AdminCollectionDetail update(@PathVariable UUID collectionId, @Valid @RequestBody UpdateCollectionRequest request) {
        return collections.update(collectionId, request.expectedVersion(), request.revision(), actors.resolve());
    }

    @Operation(operationId = "publishAdminCollection")
    @PostMapping("/{collectionId}/publish")
    AdminCollectionDetail publish(@PathVariable UUID collectionId,
            @Valid @RequestBody CollectionVersionRequest request) {
        return collections.setPublished(collectionId, request.expectedVersion(), true, request.cityCode(),
                actors.resolve());
    }

    @Operation(operationId = "unpublishAdminCollection")
    @PostMapping("/{collectionId}/unpublish")
    AdminCollectionDetail unpublish(@PathVariable UUID collectionId,
            @Valid @RequestBody CollectionVersionRequest request) {
        return collections.setPublished(collectionId, request.expectedVersion(), false, request.cityCode(),
                actors.resolve());
    }

    @DeleteMapping("/{collectionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAdminCollection(@PathVariable UUID collectionId, @Valid @RequestBody CatalogDeletionRequest request) {
        CityCode city = request.cityCode() == null ? null : new CityCode(request.cityCode());
        collections.delete(collectionId, request.expectedVersion(), city, request.reason(), actors.resolve());
    }
}
