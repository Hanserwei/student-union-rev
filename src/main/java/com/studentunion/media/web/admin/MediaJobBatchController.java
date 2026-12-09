package com.studentunion.media.web.admin;

import java.util.function.Function;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.media.application.admin.MediaJobRetryService;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.CurrentUserResolver;

@RestController
class MediaJobBatchController {
    private final BatchExecutionSupport batches;
    private final MediaJobRetryService retries;
    private final CurrentUserResolver actors;

    MediaJobBatchController(BatchExecutionSupport batches, MediaJobRetryService retries, CurrentUserResolver actors) {
        this.batches = batches;
        this.retries = retries;
        this.actors = actors;
    }

    @PostMapping("/api/v1/admin/media/jobs/batch-retry")
    @Operation(summary = "重试勾选的失败凭证处理任务")
    BatchOperationResult batchRetryMediaJobs(@Valid @RequestBody MediaBatchRetryRequest request) {
        CurrentUser actor = actors.resolve();
        return batches.executeByKey(request.jobIds(), BatchExecutionSupport.MAX_BATCH_SIZE, Function.identity(),
                id -> retries.retry(id, request.reason(), actor));
    }
}
