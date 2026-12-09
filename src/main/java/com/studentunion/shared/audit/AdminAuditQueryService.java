package com.studentunion.shared.audit;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.jdbc.JdbcListQuery;

/** 在同一数据库快照内检索审计记录与总数，同一时刻的操作按 UUID 稳定分页。 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminAuditQueryService {
    private final JdbcClient jdbc;
    private final JsonMapper json;

    AdminAuditQueryService(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** 返回各显式条件交集内的不可变记录，省略城市时可检索全站操作。 */
    public PageResult<AdminAuditRecord> search(AdminAuditFilter filter, PageQuery page) {
        JdbcListQuery query = filtered(filter);
        long total = query.count();
        List<AdminAuditRecord> records = query.page("*", page).query(this::read).list();
        return new PageResult<>(records, page, total);
    }

    /** 仅导出可追溯标识和操作元数据。自由文本原因与结构化详情留在审计详情中。 */
    public JdbcClient.StatementSpec export(AdminAuditFilter filter, int limit) {
        return filtered(filter).first("""
                id, actor_user_id, array_to_string(actor_roles, ',') AS actor_roles, module, action,
                target_type, target_id, city_code, trace_id, occurred_at AS occurred_at_utc
                """, limit);
    }

    private JdbcListQuery filtered(AdminAuditFilter filter) {
        StringBuilder where = new StringBuilder(" FROM admin_audit_log WHERE true");
        Map<String, Object> bindings = new HashMap<>();
        condition(where, bindings, "actor_user_id", filter.actorUserId());
        condition(where, bindings, "module", filter.module());
        condition(where, bindings, "action", filter.action());
        condition(where, bindings, "target_type", filter.targetType());
        condition(where, bindings, "target_id", filter.targetId());
        condition(where, bindings, "city_code", filter.cityCode());
        if (filter.from() != null) {
            where.append(" AND occurred_at >= :start");
            bindings.put("start", Timestamp.from(filter.from()));
        }
        if (filter.to() != null) {
            where.append(" AND occurred_at < :endTime");
            bindings.put("endTime", Timestamp.from(filter.to()));
        }
        return new JdbcListQuery(where.toString(), "occurred_at DESC, id DESC", sql -> jdbc.sql(sql).params(bindings));
    }

    /** 在一次聚合查询中返回全站可选筛选值，空库返回三个空列表。 */
    public AdminAuditFacets facets() {
        return jdbc.sql("""
                SELECT coalesce(array_agg(DISTINCT module ORDER BY module), '{}') AS modules,
                       coalesce(array_agg(DISTINCT action ORDER BY action), '{}') AS actions,
                       coalesce(array_agg(DISTINCT target_type ORDER BY target_type), '{}') AS target_types
                FROM admin_audit_log
                """).query((row, index) -> new AdminAuditFacets(
                        List.of((String[]) row.getArray("modules").getArray()),
                        List.of((String[]) row.getArray("actions").getArray()),
                        List.of((String[]) row.getArray("target_types").getArray()))).single();
    }

    private static void condition(StringBuilder where, Map<String, Object> bindings, String column,
            @Nullable Object value) {
        if (value != null) {
            where.append(" AND ").append(column).append("=:").append(column);
            bindings.put(column, value);
        }
    }

    private AdminAuditRecord read(ResultSet row, int index) throws SQLException {
        return new AdminAuditRecord(row.getObject("id", UUID.class), row.getObject("actor_user_id", UUID.class),
                List.of((String[]) row.getArray("actor_roles").getArray()), row.getString("module"),
                row.getString("action"), row.getString("target_type"), row.getString("target_id"), row.getString("city_code"),
                row.getString("reason"), json.readTree(row.getString("detail_json")), row.getString("trace_id"),
                row.getTimestamp("occurred_at").toInstant());
    }
}
