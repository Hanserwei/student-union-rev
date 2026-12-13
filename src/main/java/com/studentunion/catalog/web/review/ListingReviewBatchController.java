package com.studentunion.catalog.web.review;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.application.review.ListingReviews;
import com.studentunion.catalog.domain.listing.ReviewFindings;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.shared.web.batch.BatchReasonRequest;
import com.studentunion.shared.web.city.CityContextHolder;

/** 先校验工作台的城市授权，单条事务仍须复核授权，以处理批次执行期间的权限撤回。 */
@RestController
@RequestMapping("/api/v1/review/listings")
class ListingReviewBatchController {
    private static final String VERIFY_HELP = "须分别确认本批档案内容合法且已取得发布授权。任一项为 false 时整批返回 409。核验通过后仍须由管理员单独发布。";

    private final ListingReviews reviews;
    private final CurrentUserResolver actors;
    private final ReviewCityAuthorizer authorization;
    private final BatchExecutionSupport batches;

    ListingReviewBatchController(ListingReviews reviews, CurrentUserResolver actors, ReviewCityAuthorizer authorization,
            BatchExecutionSupport batches) {
        this.reviews = reviews;
        this.actors = actors;
        this.authorization = authorization;
        this.batches = batches;
    }

    @PostMapping("/batch-verify")
    @Operation(operationId = "batchVerifyReviewListings", summary = "在当前授权城市批量核验档案", description = VERIFY_HELP)
    BatchOperationResult verify(@Valid @RequestBody ListingBatchVerificationRequest request) {
        CityCode city = CityContextHolder.requireCurrentCity();
        CurrentUser actor = actors.resolve();
        authorization.requireReview(actor, city);

        ReviewFindings findings = request.findings();
        if (!findings.approved()) {
            throw new ConflictException("批量核验须同时确认内容合法与发布授权");
        }
        return batches.execute(request.items(),
                (id, version) -> reviews.verify(actor, city, id, version, findings, request.note()).version());
    }

    @PostMapping("/batch-revoke")
    @Operation(operationId = "batchRevokeReviewListings", summary = "在当前授权城市批量撤销档案核验", description = "同步下架，逐条记录撤销理由。")
    BatchOperationResult revoke(@Valid @RequestBody BatchReasonRequest request) {
        CityCode city = CityContextHolder.requireCurrentCity();
        CurrentUser actor = actors.resolve();
        authorization.requireReview(actor, city);

        return batches.execute(request.items(),
                (id, version) -> reviews.revoke(actor, city, id, version, request.reason()).version());
    }
}
