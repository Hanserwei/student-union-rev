package com.studentunion.report.web;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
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

import com.studentunion.report.application.ReportQueries;
import com.studentunion.report.application.ReportSubmissions;
import com.studentunion.report.application.view.PublicReportDetail;
import com.studentunion.report.application.view.PublicReportSummary;
import com.studentunion.report.application.view.SubmissionReceipt;
import com.studentunion.report.domain.form.ReportFormOptions;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.PageParameters;
import com.studentunion.shared.web.city.CityContextHolder;

@RestController
@RequestMapping("/api/v1/public")
class PublicReportsController {
    private final ReportQueries publicReports;
    private final ReportSubmissions submissions;
    private final CurrentUserResolver users;

    PublicReportsController(ReportQueries publicReports, ReportSubmissions submissions, CurrentUserResolver users) {
        this.publicReports = publicReports;
        this.submissions = submissions;
        this.users = users;
    }

    @GetMapping("/reports/form-options")
    ReportFormOptions options() {
        return ReportFormOptions.STANDARD;
    }

    @GetMapping("/listings/{displayCode}/reports")
    PageResult<PublicReportSummary> list(@PathVariable String displayCode,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return publicReports.list(CityContextHolder.requireCurrentCity(), displayCode, PageParameters.of(page, size));
    }

    @Operation(operationId = "getPublicReport")
    @GetMapping("/reports/{reportId}")
    PublicReportDetail detail(@PathVariable UUID reportId) {
        return publicReports.detail(CityContextHolder.requireCurrentCity(), reportId);
    }

    @PostMapping("/listings/{displayCode}/reports")
    @ResponseStatus(HttpStatus.CREATED)
    SubmissionReceipt submit(@PathVariable String displayCode, @RequestBody @Valid SubmitReportRequest request) {
        return submissions.submit(CityContextHolder.requireCurrentCity(), displayCode, users.resolve(),
                Boolean.TRUE.equals(request.anonymous()), request.content(), request.claims());
    }
}
