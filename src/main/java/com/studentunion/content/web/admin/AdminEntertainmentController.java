package com.studentunion.content.web.admin;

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

import com.studentunion.content.application.admin.EntertainmentEditor;
import com.studentunion.content.application.admin.draft.EntertainmentDraft;
import com.studentunion.content.application.admin.view.AdminEntertainmentCard;
import com.studentunion.content.application.admin.view.AdminEntertainmentDetail;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;
import com.studentunion.content.infrastructure.admin.AdminEntertainmentReader;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.web.PageParameters;
import com.studentunion.shared.web.VersionedReasonRequest;

/** 娱乐文章的管理员查询、资料修订与状态操作。 */
@RestController
@RequestMapping("/api/v1/admin/content/entertainments")
class AdminEntertainmentController {
    private final AdminEntertainmentReader reads;
    private final EntertainmentEditor writes;

    AdminEntertainmentController(AdminEntertainmentReader reads, EntertainmentEditor writes) {
        this.reads = reads;
        this.writes = writes;
    }

    @Operation(operationId = "listAdminEntertainments")
    @GetMapping
    PageResult<AdminEntertainmentCard> list(
            @RequestParam @Nullable String cityCode,
            @RequestParam @Nullable EntertainmentCategory category,
            @RequestParam @Nullable PublishStatus publishStatus,
            @RequestParam @Nullable Boolean featured,
            @RequestParam @Nullable String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageQuery.DEFAULT_SIZE) int size) {
        return reads.list(cityCode, category, publishStatus, featured, q, PageParameters.of(page, size));
    }

    @GetMapping("/{id}")
    AdminEntertainmentDetail adminEntertainmentDetail(@PathVariable UUID id) {
        return reads.detail(id);
    }

    @Operation(operationId = "createAdminEntertainment")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ContentRevision create(@Valid @RequestBody EntertainmentDraft request) {
        return writes.create(request);
    }

    @Operation(operationId = "editAdminEntertainment")
    @PutMapping("/{id}")
    ContentRevision edit(@PathVariable UUID id, @Valid @RequestBody EntertainmentDraft request) {
        return writes.edit(id, request);
    }

    @Operation(operationId = "publishAdminEntertainment")
    @PostMapping("/{id}/publish")
    ContentRevision publish(@PathVariable UUID id, @Valid @RequestBody PublicationRequest request) {
        return writes.publish(id, request.cityCode(), request.expectedVersion(), request.publishedAt());
    }

    @Operation(operationId = "unpublishAdminEntertainment")
    @PostMapping("/{id}/unpublish")
    ContentRevision unpublish(@PathVariable UUID id, @Valid @RequestBody ContentVersionRequest request) {
        return writes.unpublish(id, request.cityCode(), request.expectedVersion());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAdminEntertainment(@PathVariable UUID id, @Valid @RequestBody VersionedReasonRequest request) {
        writes.delete(id, request.expectedVersion(), request.reason());
    }

    @PatchMapping("/{id}/featured")
    ContentRevision featureAdminEntertainment(@PathVariable UUID id, @Valid @RequestBody EntertainmentFeatureRequest request) {
        return writes.feature(id, request.expectedVersion(), request.featured());
    }
}
