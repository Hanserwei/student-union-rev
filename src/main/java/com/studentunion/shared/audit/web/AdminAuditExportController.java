package com.studentunion.shared.audit.web;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.shared.audit.AdminAuditFilter;
import com.studentunion.shared.audit.AdminAuditQueryService;
import com.studentunion.shared.export.AdminExportResponses;

@RestController
class AdminAuditExportController {
    private static final String AUDIT_MODULE = "audit";

    private final AdminAuditQueryService reads;
    private final AdminExportResponses exports;

    AdminAuditExportController(AdminAuditQueryService reads, AdminExportResponses exports) {
        this.reads = reads;
        this.exports = exports;
    }

    @GetMapping(value = "/api/v1/admin/audit-logs/export", produces = {AdminExportResponses.CSV,
            AdminExportResponses.XLSX})
    @Operation(summary = "导出操作审计台账")
    void exportAdminAuditLogs(@RequestParam @Nullable UUID actorUserId, @RequestParam @Nullable String module,
            @RequestParam @Nullable String action, @RequestParam @Nullable String targetType,
            @RequestParam @Nullable String targetId, @RequestParam @Nullable String cityCode,
            @RequestParam @Nullable Instant from, @RequestParam @Nullable Instant to,
            @RequestParam(defaultValue = "csv") String format, HttpServletResponse response)
            throws IOException {
        var filter = new AdminAuditFilter(actorUserId, module, action, targetType, targetId, cityCode, from, to);
        exports.send(response, AUDIT_MODULE, "audit-logs", format, limit -> reads.export(filter, limit));
    }
}
