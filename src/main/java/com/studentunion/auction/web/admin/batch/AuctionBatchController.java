package com.studentunion.auction.web.admin.batch;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.auction.application.AuctionAdminService;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.CurrentUserResolver;

/** 调用单场治理用例，由场次锁串行化出价、结算及退款。 */
@RestController
@RequestMapping("/api/v1/admin/auctions")
class AuctionBatchController {
    private final BatchExecutionSupport batches;
    private final AuctionAdminService auctions;
    private final CurrentUserResolver actors;

    AuctionBatchController(BatchExecutionSupport batches, AuctionAdminService auctions, CurrentUserResolver actors) {
        this.batches = batches;
        this.auctions = auctions;
        this.actors = actors;
    }

    @PostMapping("/batch-activate")
    @Operation(operationId = "batchActivateAdminAuctions", summary = "批量上架待开拍场次")
    BatchOperationResult activate(@Valid @RequestBody AuctionBatchRequest request) {
        CurrentUser actor = actors.resolve();
        return batches.execute(request.items(), (id, version) -> auctions.activate(id, version, actor).version());
    }

    @PostMapping("/batch-settle")
    @Operation(operationId = "batchSettleAdminAuctions", summary = "逐场交割已到实际截止时间的竞拍")
    BatchOperationResult settle(@Valid @RequestBody AuctionBatchRequest request) {
        CurrentUser actor = actors.resolve();
        return batches.execute(request.items(), (id, version) -> auctions.settleNow(id, version, actor).version());
    }

    @PostMapping("/batch-cancel")
    @Operation(operationId = "batchCancelAdminAuctions", summary = "逐场取消并退还全部参与者的冻结积分")
    BatchOperationResult cancel(@Valid @RequestBody AuctionBatchReasonRequest request) {
        CurrentUser actor = actors.resolve();
        return batches.execute(request.items(), (id, version) -> auctions.cancel(id, version, request.reason(), actor).version());
    }

    @PostMapping("/batch-delete")
    @Operation(operationId = "batchDeleteAdminAuctions", summary = "批量删除无出价、持仓和资格历史的可删除场次")
    BatchOperationResult delete(@Valid @RequestBody AuctionBatchReasonRequest request) {
        CurrentUser actor = actors.resolve();
        return batches.delete(request.items(), (id, version) -> auctions.delete(id, version, request.reason(), actor));
    }
}
