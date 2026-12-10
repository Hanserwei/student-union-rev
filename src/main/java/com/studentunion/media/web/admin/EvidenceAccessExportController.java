package com.studentunion.media.web.admin;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.media.application.MediaAudit;
import com.studentunion.media.application.admin.view.EvidenceAccessAction;
import com.studentunion.media.application.admin.view.EvidenceAccessFilter;
import com.studentunion.media.infrastructure.admin.MediaOpsReader;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.export.AdminExportResponses;

@RestController
class EvidenceAccessExportController {
    private final MediaOpsReader reads;
    private final AdminExportResponses exports;

    EvidenceAccessExportController(MediaOpsReader reads, AdminExportResponses exports) {
        this.reads = reads;
        this.exports = exports;
    }

    @GetMapping(value = "/api/v1/admin/media/audit-logs/export", produces = {AdminExportResponses.CSV,
            AdminExportResponses.XLSX})
    @Operation(summary = "导出私有凭证访问审计台账")
    void exportMediaAuditLogs(@RequestParam @Nullable UUID assetId, @RequestParam @Nullable UUID reportId,
            @RequestParam @Nullable UUID actorUserId, @RequestParam @Nullable String cityCode,
            @RequestParam @Nullable EvidenceAccessAction action, @RequestParam @Nullable Boolean granted,
            @RequestParam @Nullable Instant from, @RequestParam @Nullable Instant to,
            @RequestParam(defaultValue = "csv") String format, HttpServletResponse response)
            throws IOException {
        CityCode city = cityCode == null ? null : new CityCode(cityCode);
        var filter = new EvidenceAccessFilter(assetId, reportId, actorUserId, city, action, granted, from, to);
        exports.send(response, MediaAudit.MODULE, "media-audit-logs", format,
                limit -> reads.exportAccess(filter, limit));
    }
}
