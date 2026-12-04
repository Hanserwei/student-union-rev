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

    @Operation(operationId = "listAdminAuditLogs")
    @GetMapping("/api/v1/admin/audit-logs")
    PageResult<AdminAuditRecord> list(@RequestParam(required = false) @Nullable UUID actorUserId,
            @RequestParam(required = false) @Nullable String module, @RequestParam(required = false) @Nullable String action,
            @RequestParam(required = false) @Nullable String targetType, @RequestParam(required = false) @Nullable String targetId,
            @RequestParam(required = false) @Nullable String cityCode, @RequestParam(required = false) @Nullable Instant from,
            @RequestParam(required = false) @Nullable Instant to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        AdminAuditFilter filter = new AdminAuditFilter(actorUserId, module, action, targetType, targetId, cityCode, from, to);
        return audit.search(filter, PageParameters.of(page, size));
    }
}
