package com.studentunion.incentive.web.admin.account;

import java.util.function.Function;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.ledger.ManualAdjustmentService;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.CurrentUserResolver;

/** 每位会员使用自己的账务幂等键，账本、账户余额和审计共同提交。 */
@RestController
@RequestMapping("/api/v1/admin/incentives/accounts")
class AccountBatchAdjustmentController {
    private final BatchExecutionSupport batches;
    private final ManualAdjustmentService adjustments;
    private final CurrentUserResolver actors;

    AccountBatchAdjustmentController(BatchExecutionSupport batches, ManualAdjustmentService adjustments, CurrentUserResolver actors) {
        this.batches = batches;
        this.adjustments = adjustments;
        this.actors = actors;
    }

    @PostMapping("/batch-adjustments")
    @Operation(operationId = "batchAdjustAdminAccounts", summary = "按批次幂等键逐会员订正积分或信誉")
    BatchOperationResult adjust(@Valid @RequestBody BatchAdjustmentRequest request) {
        CurrentUser actor = actors.resolve();
        return batches.executeByKey(request.userIds(), BatchExecutionSupport.MAX_BATCH_SIZE, Function.identity(),
                id -> adjustments.adjust(id, request.command(id), actor));
    }
}
