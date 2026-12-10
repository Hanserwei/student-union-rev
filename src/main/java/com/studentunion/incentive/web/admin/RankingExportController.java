package com.studentunion.incentive.web.admin;

import java.io.IOException;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.IncentiveAudit;
import com.studentunion.incentive.infrastructure.ranking.AdminRankingReader;
import com.studentunion.shared.export.AdminExportResponses;

@RestController
class RankingExportController {
    private final AdminRankingReader reads;
    private final AdminExportResponses exports;

    RankingExportController(AdminRankingReader reads, AdminExportResponses exports) {
        this.reads = reads;
        this.exports = exports;
    }

    @GetMapping(value = "/api/v1/admin/incentives/rankings/{statDate}/export", produces = {AdminExportResponses.CSV,
            AdminExportResponses.XLSX})
    @Operation(summary = "导出 UTC 统计日的发言排名")
    void exportAdminRanking(@PathVariable LocalDate statDate, @RequestParam @Nullable String q,
            @RequestParam(defaultValue = "csv") String format, HttpServletResponse response) throws IOException {
        exports.send(response, IncentiveAudit.MODULE, "rankings-" + statDate, format,
                limit -> reads.export(statDate, q, limit));
    }
}
