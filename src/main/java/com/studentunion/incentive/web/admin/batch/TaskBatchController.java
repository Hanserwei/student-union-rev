package com.studentunion.incentive.web.admin.batch;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.operations.TaskAdminService;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.web.batch.BatchReasonRequest;

/** 任务启停和删除均保留单条规则的版本检查与进度保护。 */
@RestController
@RequestMapping("/api/v1/admin/incentives/tasks")
class TaskBatchController {
    private final BatchExecutionSupport batches;
    private final TaskAdminService editor;

    TaskBatchController(BatchExecutionSupport batches, TaskAdminService editor) {
        this.batches = batches;
        this.editor = editor;
    }

    @PostMapping("/batch-status")
    @Operation(operationId = "batchChangeAdminTaskStatus", summary = "批量启停任务规则")
    BatchOperationResult status(@Valid @RequestBody TaskBatchStatusRequest request) {
        return batches.execute(request.items(), (id, version) -> editor.status(id, version, request.enabled()).version());
    }

    @PostMapping("/batch-delete")
    @Operation(operationId = "batchDeleteAdminTasks", summary = "批量删除已停用且无会员进度的任务")
    BatchOperationResult delete(@Valid @RequestBody BatchReasonRequest request) {
        return batches.delete(request.items(), (id, version) -> editor.delete(id, version, request.reason()));
    }
}
