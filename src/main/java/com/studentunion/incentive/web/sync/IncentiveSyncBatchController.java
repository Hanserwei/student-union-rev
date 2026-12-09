package com.studentunion.incentive.web.sync;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.IncentiveSyncService;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;

/** 可信批量同步沿用单次观测对有效会员、当前绑定及采样顺序的检查。 */
@RestController
@RequestMapping("/api/v1/admin/incentives")
class IncentiveSyncBatchController {
    private final BatchExecutionSupport batches;
    private final IncentiveSyncService sync;

    IncentiveSyncBatchController(BatchExecutionSupport batches, IncentiveSyncService sync) {
        this.batches = batches;
        this.sync = sync;
    }

    @PutMapping("/tasks/{taskId}/members/batch-progress")
    @Operation(operationId = "batchSyncAdminTaskProgress", summary = "逐会员同步同一任务的累计进度")
    BatchOperationResult progress(@PathVariable UUID taskId, @Valid @RequestBody TaskProgressBatchRequest request) {
        return batches.executeByKey(request.items(), BatchExecutionSupport.MAX_BATCH_SIZE, TaskProgressBatchItem::userId,
                item -> sync.task(item.userId(), taskId, item.observedValue()));
    }

    @PutMapping("/speech-samples/batch")
    @Operation(operationId = "batchSyncAdminSpeechSamples", summary = "批量补录发言日累计采样",
            description = "回执标识为 telegramUserId:statDate。未绑定有效会员及迟到的旧采样沿用单条同步的成功跳过语义。")
    BatchOperationResult speech(@Valid @RequestBody SpeechSampleBatchRequest request) {
        return batches.executeByKey(request.items(), SpeechSampleBatchRequest.MAX_SAMPLES,
                item -> item.telegramUserId() + ":" + item.statDate(),
                item -> sync.speech(item.telegramUserId(), item.statDate(), item.messageCount(), item.sampledAt()));
    }
}
