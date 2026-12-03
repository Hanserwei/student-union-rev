package com.studentunion.shared.audit;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.web.trace.RequestIdFilter;

/** 将服务端操作快照追加至调用方事务。业务保存、决策流水及审计记录共同提交或回滚。 */
@Service
public class AdminAuditRecorder {
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Clock clock;

    AdminAuditRecorder(JdbcClient jdbc, JsonMapper json, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
    }

    /**
     * 记录已认证操作者和目标。detail 仅接收白名单内的状态、布尔决定、版本和对象 UUID。
     * @throws IllegalArgumentException 结构化详情包含未获准留存的键或类型
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(CurrentUser actor, String module, String action, String targetType, String targetId,
            @Nullable CityCode city, @Nullable String reason, Map<String, ?> detail) {
        detail.forEach(AdminAuditRecorder::checkAttribute);
        String roles = actor.roles().stream().map(ActorRole::roleName).sorted().collect(Collectors.joining(","));
        jdbc.sql("""
                INSERT INTO admin_audit_log (id, actor_user_id, actor_roles, module, action, target_type, target_id,
                    city_code, reason, detail_json, trace_id, occurred_at)
                VALUES (:id, :actor, string_to_array(:roles, ','), :module, :action, :type, :target,
                    :city, :reason, CAST(:detail AS jsonb), :trace, :at)
                """).param("id", UUID.randomUUID()).param("actor", UUID.fromString(Objects.requireNonNull(actor.principalId())))
                .param("roles", roles).param("module", module).param("action", action)
                .param("type", targetType).param("target", targetId).param("city", city == null ? null : city.value())
                .param("reason", reason).param("detail", json.writeValueAsString(detail))
                .param("trace", RequestIdFilter.currentOrNew()).param("at", Timestamp.from(clock.instant())).update();
    }

    // 只允许各业务明确列举的字段和值，防止序列化整个请求、凭据、文件元数据或私有路径。
    private static void checkAttribute(String key, Object value) {
        boolean valid = switch (key) {
            case "version" -> value instanceof Long || value instanceof Integer;
            case "mediaId", "eventId" -> value instanceof UUID;
            case "pinned", "enabled", "complianceVerified", "evidenceVerified", "authorizedMediaBonus" -> value instanceof Boolean;
            case "publishStatus", "complianceStatus", "availabilityStatus" ->
                    Set.of("DRAFT", "PUBLISHED", "UNPUBLISHED", "PENDING", "VERIFIED", "REVOKED",
                            "OPEN", "RESTING", "UNKNOWN").contains(value instanceof Enum<?> state ? state.name() : value);
            default -> false;
        };
        if (!valid) {
            throw new IllegalArgumentException("审计详情字段未获准留存");
        }
    }
}
