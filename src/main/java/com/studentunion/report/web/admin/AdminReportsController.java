package com.studentunion.report.web.admin;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.report.application.admin.AdminReportRow;
import com.studentunion.report.application.admin.AdminReportStats;
import com.studentunion.report.application.review.ReviewQueueFilter;
import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.infrastructure.ReviewQueueReader;
import com.studentunion.report.web.QueueStatus;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.web.PageParameters;

/** 报告运营范围由管理员显式选择，省略城市即读取全站。 */
@RestController
@RequestMapping("/api/v1/admin/reports")
class AdminReportsController {
    private final ReviewQueueReader reader;

    AdminReportsController(ReviewQueueReader reader) {
        this.reader = reader;
    }

    @GetMapping
    @Operation(operationId = "listAdminReports", description = "按显式城市及审核条件检索报告，默认包含全站所有审核状态。")
    PageResult<AdminReportRow> list(@RequestParam(required = false) @Nullable String cityCode,
            @RequestParam(defaultValue = "ALL") QueueStatus reviewStatus,
            @RequestParam(required = false) @Nullable ComplianceStatus complianceStatus,
            @RequestParam(required = false) @Nullable UUID listingId,
            @RequestParam(required = false) @Nullable Boolean hasEvidence,
            @RequestParam(required = false) @Nullable Boolean pinned,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var filter = new ReviewQueueFilter(reviewStatus.selected(), complianceStatus, listingId, hasEvidence, pinned);
        return reader.adminList(cityCode == null ? null : new CityCode(cityCode), filter, PageParameters.of(page, size));
    }

    @GetMapping("/stats")
    @Operation(operationId = "getAdminReportStats", description = "汇总全站或显式城市的审核状态和 UTC 当日通过决策数。")
    AdminReportStats stats(@RequestParam(required = false) @Nullable String cityCode) {
        return reader.stats(cityCode == null ? null : new CityCode(cityCode));
    }
}
