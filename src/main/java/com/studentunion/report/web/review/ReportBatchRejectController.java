package com.studentunion.report.web.review;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.report.application.ReportReviews;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.shared.web.batch.BatchReasonRequest;
import com.studentunion.shared.web.city.CityContextHolder;

/** 在当前授权审核城市逐份驳回待审报告。 */
@RestController
class ReportBatchRejectController {
    private final ReportReviews reviews;
    private final CurrentUserResolver actors;
    private final ReviewCityAuthorizer authorization;
    private final BatchExecutionSupport batches;

    ReportBatchRejectController(ReportReviews reviews, CurrentUserResolver actors, ReviewCityAuthorizer authorization,
            BatchExecutionSupport batches) {
        this.reviews = reviews;
        this.actors = actors;
        this.authorization = authorization;
        this.batches = batches;
    }

    @PostMapping("/api/v1/review/reports/batch-reject")
    @Operation(operationId = "batchRejectReviewReports", summary = "在当前授权城市批量驳回待审报告")
    BatchOperationResult reject(@Valid @RequestBody BatchReasonRequest request) {
        CityCode city = CityContextHolder.requireCurrentCity();
        CurrentUser actor = actors.resolve();
        // 先拒绝无权进入工作台的请求；单条用例仍在事务内独立复核权限，以处理批次执行期间的授权撤回。
        authorization.requireReview(actor, city);
        return batches.execute(request.items(), (id, version) -> reviews.reject(id, city, actor, request.reason(), version));
    }
}
