package com.studentunion.content.web.admin;

import java.util.UUID;

import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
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

    @GetMapping
    PageResult<AdminAnnouncementCard> list(
            @RequestParam(required = false) @Nullable String cityCode,
            @RequestParam(required = false) @Nullable AnnouncementCategory category,
            @RequestParam(required = false) @Nullable PublishStatus publishStatus,
            @RequestParam(required = false) @Nullable Boolean pinned,
            @RequestParam(required = false) @Nullable String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageQuery.DEFAULT_SIZE) int size) {
        return reads.list(cityCode, category, publishStatus, pinned, q, PageParameters.of(page, size));
    }

    @GetMapping("/{id}")
    AdminAnnouncementDetail adminAnnouncementDetail(@PathVariable UUID id) {
        return reads.detail(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ContentRevision create(@Valid @RequestBody AnnouncementDraft request) {
        return writes.create(request);
    }

    @PutMapping("/{id}")
    ContentRevision edit(@PathVariable UUID id, @Valid @RequestBody AnnouncementDraft request) {
        return writes.edit(id, request);
    }

    @PostMapping("/{id}/publish")
    ContentRevision publish(@PathVariable UUID id, @Valid @RequestBody PublicationRequest request) {
        return writes.publish(id, request.cityCode(), request.expectedVersion(), request.publishedAt());
    }

    @PostMapping("/{id}/unpublish")
    ContentRevision unpublish(@PathVariable UUID id, @Valid @RequestBody ContentVersionRequest request) {
        return writes.unpublish(id, request.cityCode(), request.expectedVersion());
    }
}
