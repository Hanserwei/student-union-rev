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

import com.studentunion.content.application.admin.FaqEditor;
import com.studentunion.content.application.admin.draft.FaqDraft;
import com.studentunion.content.application.admin.view.AdminFaq;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.infrastructure.admin.AdminBulletinReader;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.web.PageParameters;
import com.studentunion.shared.web.VersionedReasonRequest;

/** 问答的管理员查询、资料修订与状态操作。 */
@RestController
@RequestMapping("/api/v1/admin/content/faqs")
class AdminFaqController {
    private final AdminBulletinReader reads;
    private final FaqEditor writes;

    AdminFaqController(AdminBulletinReader reads, FaqEditor writes) {
        this.reads = reads;
        this.writes = writes;
    }

    @PatchMapping("/order")
    List<ContentRevision> reorderAdminFaqs(@Valid @RequestBody ContentOrderRequest request) {
        return writes.reorder(request.cityCode(), request.items());
    }

    @Operation(operationId = "listAdminFaqs")
    @GetMapping
    PageResult<AdminFaq> list(
            @RequestParam @Nullable String cityCode,
            @RequestParam @Nullable String category,
            @RequestParam @Nullable PublishStatus publishStatus,
            @RequestParam @Nullable String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageQuery.DEFAULT_SIZE) int size) {
        return reads.faqs(cityCode, category, publishStatus, q, PageParameters.of(page, size));
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getAdminFaq")
    AdminFaq detail(@PathVariable UUID id) {
        return reads.faq(id);
    }

    @Operation(operationId = "createAdminFaq")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ContentRevision create(@Valid @RequestBody FaqDraft request) {
        return writes.create(request);
    }

    @Operation(operationId = "editAdminFaq")
    @PutMapping("/{id}")
    ContentRevision edit(@PathVariable UUID id, @Valid @RequestBody FaqDraft request) {
        return writes.edit(id, request);
    }

    @Operation(operationId = "publishAdminFaq")
    @PostMapping("/{id}/publish")
    ContentRevision publish(@PathVariable UUID id, @Valid @RequestBody ContentVersionRequest request) {
        return writes.publish(id, request.cityCode(), request.expectedVersion());
    }

    @Operation(operationId = "unpublishAdminFaq")
    @PostMapping("/{id}/unpublish")
    ContentRevision unpublish(@PathVariable UUID id, @Valid @RequestBody ContentVersionRequest request) {
        return writes.unpublish(id, request.cityCode(), request.expectedVersion());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAdminFaq(@PathVariable UUID id, @Valid @RequestBody VersionedReasonRequest request) {
        writes.delete(id, request.expectedVersion(), request.reason());
    }
}
