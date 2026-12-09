package com.studentunion.identity.web.admin.batch;

import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.identity.application.admin.IdentityGovernanceService;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.batch.BatchReasonRequest;

/** 每项沿用请求中的管理员身份，单条用例在目标事务内核对治理权限与账号状态。 */
@RestController
@RequestMapping("/api/v1/admin/users")
class IdentityBatchController {
    private final BatchExecutionSupport batches;
    private final IdentityGovernanceService governance;
    private final CurrentUserResolver actors;

    IdentityBatchController(BatchExecutionSupport batches, IdentityGovernanceService governance, CurrentUserResolver actors) {
        this.batches = batches;
        this.governance = governance;
        this.actors = actors;
    }

    @PostMapping("/batch-suspend")
    @Operation(operationId = "batchSuspendAdminUsers", summary = "批量停用账号并吊销有效会话")
    BatchOperationResult suspend(@Valid @RequestBody BatchReasonRequest request) {
        CurrentUser actor = actors.resolve();
        return batches.execute(request.items(), (id, version) -> governance.suspend(id, version, request.reason(), actor));
    }

    @PostMapping("/batch-activate")
    @Operation(operationId = "batchActivateAdminUsers", summary = "批量恢复停用账号")
    BatchOperationResult activate(@Valid @RequestBody BatchReasonRequest request) {
        CurrentUser actor = actors.resolve();
        return batches.execute(request.items(), (id, version) -> governance.activate(id, version, request.reason(), actor));
    }

    @PostMapping("/batch-revoke-sessions")
    @Operation(operationId = "batchRevokeAdminUserSessions", summary = "批量吊销其他账号的全部有效会话")
    BatchOperationResult revoke(@Valid @RequestBody BatchRevokeSessionsRequest request) {
        CurrentUser actor = actors.resolve();
        return batches.executeByKey(request.userIds(), BatchExecutionSupport.MAX_BATCH_SIZE, Function.identity(),
                id -> governance.revokeSessions(id, request.reason(), actor));
    }

    @PutMapping("/batch-review-cities")
    @Operation(operationId = "batchReplaceAdminUserReviewCities", summary = "批量替换审核员的动态分城授权")
    BatchOperationResult reviewCities(@Valid @RequestBody BatchReviewCitiesRequest request) {
        Set<CityCode> cities = request.cityCodes().stream().map(CityCode::new).collect(Collectors.toUnmodifiableSet());
        governance.requireEnabledCities(cities);
        CurrentUser actor = actors.resolve();
        return batches.executeByKey(request.userIds(), BatchExecutionSupport.MAX_BATCH_SIZE, Function.identity(),
                id -> governance.replaceCities(id, cities, request.reason(), actor));
    }
}
