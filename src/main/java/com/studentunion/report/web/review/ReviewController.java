package com.studentunion.report.web.review;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.report.application.ReportReviews;
import com.studentunion.report.application.ReviewReadService;
import com.studentunion.report.application.review.ReviewEventView;
import com.studentunion.report.application.review.ReviewQueueFilter;
import com.studentunion.report.application.review.ReviewStats;
import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.application.view.ReviewQueueItem;
import com.studentunion.report.application.view.ReviewReportDetail;
import com.studentunion.report.web.QueueStatus;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.PageParameters;
import com.studentunion.shared.web.city.CityContextHolder;

@RestController
@RequestMapping("/api/v1/review/reports")
class ReviewController {
    private final ReviewReadService reads;
    private final ReportReviews reviews;
    private final CurrentUserResolver actors;

    ReviewController(ReviewReadService reads, ReportReviews reviews, CurrentUserResolver actors) {
        this.reads = reads;
        this.reviews = reviews;
        this.actors = actors;
    }

    @GetMapping
    @Operation(operationId = "pending", description = "默认返回本城待审报告，可按审核与合规状态查询历史。")
    PageResult<ReviewQueueItem> list(@RequestParam(defaultValue = "PENDING_REVIEW") QueueStatus reviewStatus,
            @RequestParam(required = false) @Nullable ComplianceStatus complianceStatus,
            @RequestParam(required = false) @Nullable UUID listingId,
            @RequestParam(required = false) @Nullable Boolean hasEvidence,
            @RequestParam(required = false) @Nullable Boolean pinned, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var filter = new ReviewQueueFilter(reviewStatus.selected(), complianceStatus, listingId, hasEvidence, pinned);
        return reads.list(CityContextHolder.requireCurrentCity(), actors.resolve(), filter, PageParameters.of(page, size));
    }

    @GetMapping("/stats")
    ReviewStats stats() {
        return reads.stats(CityContextHolder.requireCurrentCity(), actors.resolve());
    }

    @GetMapping("/{id}/events")
    List<ReviewEventView> events(@PathVariable UUID id) {
        return reads.events(id, CityContextHolder.requireCurrentCity(), actors.resolve());
    }

    @GetMapping("/{id}")
    ReviewReportDetail detail(@PathVariable UUID id) {
        return reads.detail(id, CityContextHolder.requireCurrentCity(), actors.resolve());
    }

    @PostMapping("/{id}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void approve(@PathVariable UUID id, @Valid @RequestBody ApprovalRequest request) {
        boolean compliant = request.adultVerified() && request.contentLawful() && request.publicationAuthorized();
        reviews.approve(id, CityContextHolder.requireCurrentCity(), actors.resolve(), compliant,
                request.evidenceVerified(), request.authorizedMediaBonus(), request.verifiedAt(),
                request.publicSignatureAuthorized() ? request.publicVerifierLabel() : null, request.expectedVersion());
    }

    @PostMapping("/{id}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reject(@PathVariable UUID id, @Valid @RequestBody DecisionReason request) {
        reviews.reject(id, CityContextHolder.requireCurrentCity(), actors.resolve(), request.reason(), request.expectedVersion());
    }

    @PostMapping("/{id}/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable UUID id, @Valid @RequestBody DecisionReason request) {
        reviews.revokeCompliance(id, CityContextHolder.requireCurrentCity(), actors.resolve(), request.reason(), request.expectedVersion());
    }
}
