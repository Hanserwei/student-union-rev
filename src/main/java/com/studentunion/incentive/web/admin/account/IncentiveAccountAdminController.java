package com.studentunion.incentive.web.admin.account;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.ledger.AdminAccountQueries;
import com.studentunion.incentive.application.ledger.ManualAdjustmentService;
import com.studentunion.incentive.application.ledger.view.AdjustmentReceipt;
import com.studentunion.incentive.application.ledger.view.AdminAccountSnapshot;
import com.studentunion.incentive.application.ledger.view.ReputationEntry;
import com.studentunion.incentive.application.personal.view.PointsLedgerEntry;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.PageParameters;

/** 管理员可跨会员核账，写操作的审计主体独立取自当前会话。 */
@RestController
@RequestMapping("/api/v1/admin/incentives/accounts/{userId}")
class IncentiveAccountAdminController {
    private final AdminAccountQueries queries;
    private final ManualAdjustmentService adjustments;
    private final CurrentUserResolver actors;

    IncentiveAccountAdminController(AdminAccountQueries queries, ManualAdjustmentService adjustments,
            CurrentUserResolver actors) {
        this.queries = queries;
        this.adjustments = adjustments;
        this.actors = actors;
    }

    @GetMapping
    AdminAccountSnapshot account(@PathVariable UUID userId) {
        return queries.account(userId);
    }

    @GetMapping("/points-ledger")
    PageResult<PointsLedgerEntry> points(@PathVariable UUID userId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return queries.points(userId, PageParameters.of(page, size));
    }

    @GetMapping("/reputation-events")
    PageResult<ReputationEntry> reputation(@PathVariable UUID userId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return queries.reputation(userId, PageParameters.of(page, size));
    }

    @PostMapping("/adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    AdjustmentReceipt adjust(@PathVariable UUID userId, @RequestBody @Valid AdjustmentRequest request) {
        return adjustments.adjust(userId, request.command(), actors.resolve());
    }
}
