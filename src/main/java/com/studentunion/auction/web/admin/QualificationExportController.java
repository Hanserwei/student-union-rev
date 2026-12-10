package com.studentunion.auction.web.admin;

import java.io.IOException;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.auction.application.AuctionAudit;
import com.studentunion.auction.infrastructure.AdminAuctionReader;
import com.studentunion.shared.export.AdminExportResponses;

@RestController
class QualificationExportController {
    private final AdminAuctionReader reads;
    private final AdminExportResponses exports;

    QualificationExportController(AdminAuctionReader reads, AdminExportResponses exports) {
        this.reads = reads;
        this.exports = exports;
    }

    @GetMapping(value = "/api/v1/admin/auctions/qualifications/export", produces = {AdminExportResponses.CSV,
            AdminExportResponses.XLSX})
    @Operation(summary = "导出中标资格台账")
    void exportAuctionQualifications(@RequestParam @Nullable UUID userId, @RequestParam @Nullable UUID auctionId,
            @RequestParam @Nullable String qualificationCode, @RequestParam @Nullable String q,
            @RequestParam(defaultValue = "csv") String format, HttpServletResponse response) throws IOException {
        exports.send(response, AuctionAudit.MODULE, "auction-qualifications", format,
                limit -> reads.exportQualifications(userId, auctionId, qualificationCode, q, limit));
    }
}
