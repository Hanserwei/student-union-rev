package com.studentunion.identity.infrastructure.admin;

import org.springframework.stereotype.Component;

import com.studentunion.shared.transfer.ExportProjection;
import com.studentunion.shared.transfer.LargeExportProvider;

/** 两类会员附件共用站内字段白名单，绑定状态不暴露第三方标识。 */
@Component
class UserExportProvider implements LargeExportProvider {
    static final String ACCOUNTS = """
             FROM user_account a LEFT JOIN external_identity e ON e.user_id = a.id AND e.provider = 'TELEGRAM'
            """;
    static final String COLUMNS = """
            a.id AS user_id, a.username, a.display_name, a.status,
            ARRAY_TO_STRING(ARRAY(SELECT r.role FROM user_role r WHERE r.user_id = a.id ORDER BY r.role), ',') AS roles,
            e.id IS NOT NULL AS telegram_bound, a.version, a.created_at AS created_at_utc
            """;

    @Override
    public String dataset() { return "users"; }

    @Override
    public ExportProjection projection() {
        return new ExportProjection("SELECT " + COLUMNS + ACCOUNTS, "created_at_utc", "user_id");
    }
}
