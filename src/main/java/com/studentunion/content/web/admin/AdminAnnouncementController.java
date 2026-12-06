package com.studentunion.content.web.admin;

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

import com.studentunion.content.application.admin.AnnouncementEditor;
import com.studentunion.content.application.admin.draft.AnnouncementDraft;
import com.studentunion.content.application.admin.view.AdminAnnouncementCard;
import com.studentunion.content.application.admin.view.AdminAnnouncementDetail;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.announcement.AnnouncementCategory;
import com.studentunion.content.infrastructure.admin.AdminAnnouncementReader;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.web.PageParameters;
import com.studentunion.shared.web.VersionedReasonRequest;

/** 公告的管理员查询、资料修订与状态操作。 */
@RestController
@RequestMapping("/api/v1/admin/content/announcements")
class AdminAnnouncementController {
    private final AdminAnnouncementReader reads;
    private final AnnouncementEditor writes;

    AdminAnnouncementController(AdminAnnouncementReader reads, AnnouncementEditor writes) {
        this.reads = reads;
        this.writes = writes;
    }

    @PatchMapping("/pin-order")
    List<ContentRevision> reorderPinnedAdminAnnouncements(@Valid @RequestBody ContentOrderRequest request) {
        return writes.reorderPinned(request.cityCode(), request.items());
    }

    @Operation(operationId = "listAdminAnnouncements")
    @GetMapping
    PageResult<AdminAnnouncementCard> list(
            @RequestParam @Nullable String cityCode,
            @RequestParam @Nullable AnnouncementCategory category,
            @RequestParam @Nullable PublishStatus publishStatus,
            @RequestParam @Nullable Boolean pinned,
            @RequestParam @Nullable String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageQuery.DEFAULT_SIZE) int size) {
        return reads.list(cityCode, category, publishStatus, pinned, q, PageParameters.of(page, size));
    }

    @GetMapping("/{id}")
    AdminAnnouncementDetail adminAnnouncementDetail(@PathVariable UUID id) {
        return reads.detail(id);
    }

    @Operation(operationId = "createAdminAnnouncement")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ContentRevision create(@Valid @RequestBody AnnouncementDraft request) {
        return writes.create(request);
    }

    @Operation(operationId = "editAdminAnnouncement")
    @PutMapping("/{id}")
    ContentRevision edit(@PathVariable UUID id, @Valid @RequestBody AnnouncementDraft request) {
        return writes.edit(id, request);
    }

    @PatchMapping("/{id}/pin")
    @Operation(operationId = "repinAdminAnnouncement")
    ContentRevision repin(@PathVariable UUID id, @Valid @RequestBody AnnouncementPinRequest request) {
        return writes.repin(id, request.cityCode(), request.expectedVersion(), request.pinned(), request.pinOrder());
    }

    @Operation(operationId = "publishAdminAnnouncement")
    @PostMapping("/{id}/publish")
    ContentRevision publish(@PathVariable UUID id, @Valid @RequestBody PublicationRequest request) {
        return writes.publish(id, request.cityCode(), request.expectedVersion(), request.publishedAt());
    }

    @Operation(operationId = "unpublishAdminAnnouncement")
    @PostMapping("/{id}/unpublish")
    ContentRevision unpublish(@PathVariable UUID id, @Valid @RequestBody ContentVersionRequest request) {
        return writes.unpublish(id, request.cityCode(), request.expectedVersion());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAdminAnnouncement(@PathVariable UUID id, @Valid @RequestBody VersionedReasonRequest request) {
        writes.delete(id, request.expectedVersion(), request.reason());
    }
}
