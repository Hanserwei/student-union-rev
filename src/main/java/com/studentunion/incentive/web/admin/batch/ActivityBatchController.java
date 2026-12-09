package com.studentunion.incentive.web.admin.batch;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.operations.ActivityAdminService;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.web.batch.BatchReasonRequest;

/** 限时活动逐项核对版本、发布状态并记录运营审计。 */
@RestController
@RequestMapping("/api/v1/admin/incentives/activities")
class ActivityBatchController {
    private final BatchExecutionSupport batches;
    private final ActivityAdminService editor;

    ActivityBatchController(BatchExecutionSupport batches, ActivityAdminService editor) {
        this.batches = batches;
        this.editor = editor;
    }

    @PostMapping("/batch-publish")
    @Operation(operationId = "batchPublishAdminActivities", summary = "批量发布限时活动")
    BatchOperationResult publish(@Valid @RequestBody ActivityBatchRequest request) {
        return batches.execute(request.items(), (id, version) -> editor.publish(id, version).version());
    }

    @PostMapping("/batch-archive")
    @Operation(operationId = "batchArchiveAdminActivities", summary = "批量归档限时活动")
    BatchOperationResult archive(@Valid @RequestBody ActivityBatchRequest request) {
        return batches.execute(request.items(), (id, version) -> editor.archive(id, version).version());
    }

    @PostMapping("/batch-delete")
    @Operation(operationId = "batchDeleteAdminActivities", summary = "批量删除可删除的限时活动")
    BatchOperationResult delete(@Valid @RequestBody BatchReasonRequest request) {
        return batches.delete(request.items(), (id, version) -> editor.delete(id, version, request.reason()));
    }
}
