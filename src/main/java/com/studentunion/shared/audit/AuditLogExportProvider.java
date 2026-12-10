package com.studentunion.shared.audit;

import org.springframework.stereotype.Component;

import com.studentunion.shared.transfer.ExportProjection;
import com.studentunion.shared.transfer.LargeExportProvider;

/** 审计附件只公开操作标识和时间，自由文本原因及结构化详情保留在受控审计检索中。 */
@Component
class AuditLogExportProvider implements LargeExportProvider {
    static final String COLUMNS = """
            id, actor_user_id, array_to_string(actor_roles, ',') AS actor_roles, module, action,
            target_type, target_id, city_code, trace_id, occurred_at AS occurred_at_utc
            """;

    @Override
    public String dataset() { return "audit-logs"; }

    @Override
    public ExportProjection projection() {
        return new ExportProjection("SELECT " + COLUMNS + " FROM admin_audit_log", "occurred_at_utc", "id");
    }
}
