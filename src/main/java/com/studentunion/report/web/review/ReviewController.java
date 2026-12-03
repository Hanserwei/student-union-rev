package com.studentunion.report.web.review;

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

import com.studentunion.report.application.ReportReviews;
import com.studentunion.report.application.ReviewReadService;
import com.studentunion.report.application.view.ReviewQueueItem;
import com.studentunion.report.application.view.ReviewReportDetail;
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
    PageResult<ReviewQueueItem> pending(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return reads.pending(CityContextHolder.requireCurrentCity(), actors.resolve(), PageParameters.of(page, size));
    }

    @GetMapping("/{id}")
    ReviewReportDetail detail(@PathVariable UUID id) {
        return reads.detail(id, CityContextHolder.requireCurrentCity(), actors.resolve());
    }

    @PostMapping("/{id}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void approve(@PathVariable UUID id, @RequestBody ApprovalRequest request) {
        boolean compliant = request.adultVerified() && request.contentLawful() && request.publicationAuthorized();
        reviews.approve(id, CityContextHolder.requireCurrentCity(), actors.resolve(), compliant,
                request.evidenceVerified(), request.authorizedMediaBonus(), request.verifiedAt(),
                request.publicSignatureAuthorized() ? request.publicVerifierLabel() : null);
    }

    @PostMapping("/{id}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reject(@PathVariable UUID id, @Valid @RequestBody DecisionReason request) {
        reviews.reject(id, CityContextHolder.requireCurrentCity(), actors.resolve(), request.reason());
    }

    @PostMapping("/{id}/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable UUID id, @Valid @RequestBody DecisionReason request) {
        reviews.revokeCompliance(id, CityContextHolder.requireCurrentCity(), actors.resolve(), request.reason());
    }
}
