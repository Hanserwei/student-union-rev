package com.studentunion.report.web.admin;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.report.application.admin.ReportPinService;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.batch.BatchPinRequest;

/** 管理员按全站唯一报告标识置顶，可显式限定本批的目标城市。 */
@RestController
class ReportBatchPinController {
    private final ReportPinService pins;
    private final CurrentUserResolver actors;
    private final BatchExecutionSupport batches;

    ReportBatchPinController(ReportPinService pins, CurrentUserResolver actors, BatchExecutionSupport batches) {
        this.pins = pins;
        this.actors = actors;
        this.batches = batches;
    }

    @PostMapping("/api/v1/admin/reports/batch-pin")
    @Operation(operationId = "batchPinAdminReports", summary = "批量调整已通过且合规报告的置顶状态")
    BatchOperationResult pin(@Valid @RequestBody BatchPinRequest request) {
        CurrentUser actor = actors.resolve();
        return batches.execute(request.items(), (id, version) ->
                pins.pin(id, request.pinned(), version, request.cityCode(), actor).version());
    }
}
