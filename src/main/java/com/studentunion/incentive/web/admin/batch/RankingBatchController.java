package com.studentunion.incentive.web.admin.batch;

import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.ranking.RankingAdminService;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;

/** 按 UTC 日期升序取日结锁，同日重放沿用单日补结用例的奖励与审计。 */
@RestController
@RequestMapping("/api/v1/admin/incentives/rankings")
class RankingBatchController {
    private final BatchExecutionSupport batches;
    private final RankingAdminService rankings;

    RankingBatchController(BatchExecutionSupport batches, RankingAdminService rankings) {
        this.batches = batches;
        this.rankings = rankings;
    }

    @PostMapping("/batch-settle")
    @Operation(operationId = "batchSettleAdminRankings", summary = "按 UTC 日期升序补结发言日榜")
    BatchOperationResult settle(@Valid @RequestBody RankingBatchRequest request) {
        List<LocalDate> dates = request.statDates().stream().sorted().toList();
        return batches.executeByKey(dates, RankingBatchRequest.MAX_DAYS, Function.identity(), rankings::settle);
    }
}
