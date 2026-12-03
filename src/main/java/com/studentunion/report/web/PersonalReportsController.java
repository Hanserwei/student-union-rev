package com.studentunion.report.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.report.application.ReportQueries;
import com.studentunion.report.application.view.PersonalReport;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.PageParameters;

@RestController
class PersonalReportsController {
    private final ReportQueries reports;
    private final CurrentUserResolver users;

    PersonalReportsController(ReportQueries reports, CurrentUserResolver users) {
        this.reports = reports;
        this.users = users;
    }

    @GetMapping("/api/v1/me/reports")
    PageResult<PersonalReport> mine(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return reports.mine(users.resolve(), PageParameters.of(page, size));
    }
}
