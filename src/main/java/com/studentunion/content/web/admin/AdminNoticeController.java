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

import com.studentunion.content.application.admin.NoticeEditor;
import com.studentunion.content.application.admin.draft.NoticeDraft;
import com.studentunion.content.application.admin.view.AdminNotice;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.content.application.admin.view.NoticeScope;
import com.studentunion.content.infrastructure.admin.AdminBulletinReader;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.web.PageParameters;
import com.studentunion.shared.web.VersionedReasonRequest;

/** 通知条的管理员查询、资料修订与状态操作。 */
@RestController
@RequestMapping("/api/v1/admin/content/notices")
class AdminNoticeController {
    private final AdminBulletinReader reads;
    private final NoticeEditor writes;

    AdminNoticeController(AdminBulletinReader reads, NoticeEditor writes) {
        this.reads = reads;
        this.writes = writes;
    }

    @PatchMapping("/order")
    List<ContentRevision> reorderAdminNotices(@Valid @RequestBody ContentOrderRequest request) {
        return writes.reorder(request.cityCode(), request.items());
    }

    @Operation(operationId = "listAdminNotices")
    @GetMapping
    PageResult<AdminNotice> list(
            @RequestParam(defaultValue = "ALL") NoticeScope scope, @RequestParam @Nullable String cityCode,
            @RequestParam @Nullable Boolean enabled, @RequestParam @Nullable Boolean activeNow,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageQuery.DEFAULT_SIZE) int size) {
        return reads.notices(scope, cityCode, enabled, activeNow, PageParameters.of(page, size));
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getAdminNotice")
    AdminNotice detail(@PathVariable UUID id) {
        return reads.notice(id);
    }

    @Operation(operationId = "createAdminNotice")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ContentRevision create(@Valid @RequestBody NoticeDraft request) {
        return writes.create(request);
    }

    @Operation(operationId = "editAdminNotice")
    @PutMapping("/{id}")
    ContentRevision edit(@PathVariable UUID id, @Valid @RequestBody NoticeDraft request) {
        return writes.edit(id, request);
    }

    @PatchMapping("/{id}/status")
    ContentRevision changeNoticeStatus(@PathVariable UUID id, @Valid @RequestBody NoticeStatusRequest request) {
        return writes.status(id, request.cityCode(), request.expectedVersion(), request.enabled());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAdminNotice(@PathVariable UUID id, @Valid @RequestBody VersionedReasonRequest request) {
        writes.delete(id, request.expectedVersion(), request.reason());
    }
}
