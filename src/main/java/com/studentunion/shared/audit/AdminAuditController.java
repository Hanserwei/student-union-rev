package com.studentunion.shared.audit;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.web.PageParameters;

@RestController
class AdminAuditController {
    private final AdminAuditQueryService audit;

    AdminAuditController(AdminAuditQueryService audit) {
        this.audit = audit;
    }

    @GetMapping("/api/v1/admin/audit-logs/facets")
    AdminAuditFacets listAdminAuditFacets() {
        return audit.facets();
    }

    @Operation(operationId = "listAdminAuditLogs")
    @GetMapping("/api/v1/admin/audit-logs")
    PageResult<AdminAuditRecord> list(@RequestParam @Nullable UUID actorUserId,
            @RequestParam @Nullable String module, @RequestParam @Nullable String action,
            @RequestParam @Nullable String targetType, @RequestParam @Nullable String targetId,
            @RequestParam @Nullable String cityCode, @RequestParam @Nullable Instant from,
            @RequestParam @Nullable Instant to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        AdminAuditFilter filter = new AdminAuditFilter(actorUserId, module, action, targetType, targetId, cityCode, from, to);
        return audit.search(filter, PageParameters.of(page, size));
    }
}
