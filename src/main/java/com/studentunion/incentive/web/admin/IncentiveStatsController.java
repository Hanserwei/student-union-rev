package com.studentunion.incentive.web.admin;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.operations.view.AdminIncentiveStats;
import com.studentunion.incentive.infrastructure.operations.IncentiveStatsReader;

/** 激励工作台的全站只读汇总。 */
@RestController
class IncentiveStatsController {
    private final IncentiveStatsReader reader;

    IncentiveStatsController(IncentiveStatsReader reader) {
        this.reader = reader;
    }

    @GetMapping("/api/v1/admin/incentives/stats")
    @Operation(description = "积分总额为任意精度整数。待结日按 UTC 自然日统计，首次结算前最近结算日为 null。")
    AdminIncentiveStats adminIncentiveStats() {
        return reader.stats();
    }
}
