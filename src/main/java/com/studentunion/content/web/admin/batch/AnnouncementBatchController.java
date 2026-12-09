package com.studentunion.content.web.admin.batch;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.content.application.admin.AnnouncementEditor;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.web.batch.BatchPinRequest;
import com.studentunion.shared.web.batch.BatchReasonRequest;

/** 公告批量运营入口，各目标沿用单条编辑事务的归属、版本及审计规则。 */
@RestController
@RequestMapping("/api/v1/admin/content/announcements")
class AnnouncementBatchController {
    private final BatchExecutionSupport batches;
    private final AnnouncementEditor announcements;

    AnnouncementBatchController(BatchExecutionSupport batches, AnnouncementEditor announcements) {
        this.batches = batches;
        this.announcements = announcements;
    }

    @PostMapping("/batch-publish")
    @Operation(operationId = "batchPublishAdminAnnouncements", summary = "批量发布公告")
    BatchOperationResult publish(@Valid @RequestBody BatchContentPublishRequest request) {
        return batches.execute(request.items(), (id, version) ->
                announcements.publish(id, request.cityCode(), version, request.publishedAt()).version());
    }

    @PostMapping("/batch-unpublish")
    @Operation(operationId = "batchUnpublishAdminAnnouncements", summary = "批量下架公告")
    BatchOperationResult unpublish(@Valid @RequestBody BatchContentScopeRequest request) {
        return batches.execute(request.items(), (id, version) ->
                announcements.unpublish(id, request.cityCode(), version).version());
    }

    @PostMapping("/batch-pin")
    @Operation(operationId = "batchPinAdminAnnouncements", summary = "批量调整公告置顶状态，置顶时按顺序追加")
    BatchOperationResult pin(@Valid @RequestBody BatchPinRequest request) {
        return batches.execute(request.items(), (id, version) ->
                announcements.repin(id, request.cityCode(), version, request.pinned(), null).version());
    }

    @PostMapping("/batch-delete")
    @Operation(operationId = "batchDeleteAdminAnnouncements", summary = "批量删除草稿或已下架公告")
    BatchOperationResult delete(@Valid @RequestBody BatchReasonRequest request) {
        return batches.delete(request.items(), (id, version) ->
                announcements.delete(id, version, request.reason()));
    }
}
