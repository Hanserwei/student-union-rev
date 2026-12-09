package com.studentunion.shared.system.web;

import java.util.function.Function;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.system.ModulithEventOpsService;

@RestController
class EventResubmissionBatchController {
    private final BatchExecutionSupport batches;
    private final ModulithEventOpsService operations;

    EventResubmissionBatchController(BatchExecutionSupport batches, ModulithEventOpsService operations) {
        this.batches = batches;
        this.operations = operations;
    }

    @PostMapping("/api/v1/admin/system/events/batch-resubmit")
    @Operation(summary = "重投勾选的 Modulith 发布记录")
    BatchOperationResult batchResubmitPublications(@Valid @RequestBody EventBatchResubmissionRequest request) {
        // 单条用例在调用监听器前释放认领行锁，批次只隔离每个目标的回执。
        return batches.executeByKey(request.publicationIds(), BatchExecutionSupport.MAX_BATCH_SIZE, Function.identity(),
                id -> operations.resubmit(id, request.reason()));
    }
}
