package com.studentunion.shared.audit;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.HashMap;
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
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.media.PublicMediaUsage;
import com.studentunion.shared.order.VersionedOrder;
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
     * 记录已认证操作者和目标。detail 按键校验值域，防止业务请求或敏感数据被整包留存。
     * @throws IllegalArgumentException 结构化详情包含未获准留存的键或类型
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(CurrentUser actor, AuditAction action, String targetId,
            @Nullable CityCode city, @Nullable String reason, Map<String, ?> detail) {
        AuditTarget target = action.target();
        record(actor, target.module(), action.code(), target.type(), targetId, city, reason, detail);
    }

    /**
     * 保留开放模块既有的审计写入接口。两个入口都要求调用方已开启事务，并共用详情白名单。
     * @deprecated 新的业务写入点应传入模块内声明的 {@link AuditAction}，以固定动作与目标类型的对应关系。
     * @throws IllegalArgumentException 结构化详情包含未获准留存的键或类型
     */
    @Deprecated(forRemoval = false)
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(CurrentUser actor, String module, String action, String targetType, String targetId,
            @Nullable CityCode city, @Nullable String reason, Map<String, ?> detail) {
        Map<String, Object> safeDetail = new HashMap<>();
        detail.forEach((key, value) -> safeDetail.put(key, checkAttribute(key, value)));
        String roles = actor.roles().stream().map(ActorRole::roleName).sorted().collect(Collectors.joining(","));
        jdbc.sql("""
                INSERT INTO admin_audit_log (id, actor_user_id, actor_roles, module, action, target_type, target_id,
                    city_code, reason, detail_json, trace_id, occurred_at)
                VALUES (:id, :actor, string_to_array(:roles, ','), :module, :action, :type, :target,
                    :city, :reason, CAST(:detail AS jsonb), :trace, :at)
                """).param("id", UUID.randomUUID())
                .param("actor", UUID.fromString(Objects.requireNonNull(actor.principalId())))
                .param("roles", roles).param("module", module).param("action", action)
                .param("type", targetType).param("target", targetId)
                .param("city", city == null ? null : city.value())
                .param("reason", reason).param("detail", json.writeValueAsString(safeDetail))
                .param("trace", RequestIdFilter.currentOrNew()).param("at", Timestamp.from(clock.instant())).update();
    }

    /** 只序列化校验后的值快照，避免集合或业务枚举的自定义序列化附带私有数据。 */
    static Object checkAttribute(String key, Object value) {
        if (value instanceof Collection<?> values) {
            return collection(key, values);
        }
        // 历史编码和标题允许长文本，审计仅保留可追溯的前 256 个 Unicode 码点。
        if (Set.of("title", "code", "displayCode", "slug").contains(key)) {
            if (!(value instanceof String text) || text.isEmpty()) {
                throw rejected();
            }
            int length = Math.min(256, text.codePointCount(0, text.length()));
            return text.substring(0, text.offsetByCodePoints(0, length));
        }
        Object name = value instanceof Enum<?> state ? state.name() : value;
        if (!validScalar(key, value, name)) {
            throw rejected();
        }
        return name;
    }

    /** 只有白名单集合可逐项转成审计值，拒绝直接序列化任意对象或未获准的角色。 */
    private static Object collection(String key, Collection<?> values) {
        return switch (key) {
            case "roles" -> {
                if (values.isEmpty()) {
                    throw rejected();
                }
                yield values.stream().map(item -> {
                    if (!(item instanceof ActorRole role) || role == ActorRole.GUEST) {
                        throw rejected();
                    }
                    return role.roleName();
                }).distinct().sorted().toList();
            }
            case "grantedCities" -> values.stream().map(AdminAuditRecorder::city).distinct().sorted().toList();
            case "orders" -> values.stream().map(AdminAuditRecorder::orderDetail).toList();
            case "orderedMediaIds", "removedMediaIds" -> values.stream().map(item -> {
                if (!(item instanceof UUID id)) {
                    throw rejected();
                }
                return id;
            }).toList();
            default -> throw rejected();
        };
    }

    /** 计数允许零，金额和文件长度必须为正。需要业务类型的字段保留原值校验。 */
    private static boolean validScalar(String key, Object value, Object name) {
        return switch (key) {
            case "version" -> value instanceof Long || value instanceof Integer;
            case "mediaId", "eventId", "ledgerEntryId", "winnerUserId", "jobId", "publicationId" ->
                value instanceof UUID;
            case "usage" -> value instanceof PublicMediaUsage;
            case "mediaType" -> named(name, "IMAGE", "VIDEO");
            case "objectKey", "thumbnailObjectKey" ->
                value instanceof String objectKey && PublicMediaUrl.isObjectKey(objectKey);
            case "sizeBytes", "thumbnailSizeBytes" -> value instanceof Long size && size > 0;
            case "dryRun", "pinned", "enabled", "quickFilter", "complianceVerified", "evidenceVerified",
                    "authorizedMediaBonus" ->
                value instanceof Boolean;
            case "format" -> named(value, "csv", "xlsx", "json", "zip");
            case "amount" -> value instanceof Long amount && amount > 0;
            case "statDate" -> date(value);
            case "processedRows", "failedRows", "reorderedCount", "revokedSessionCount", "settledCount",
                    "refundedCount",
                    "purgedExpiredCount", "purgedOrphanCount", "resubmittedCount", "exportedCount" ->
                value instanceof Integer count && count >= 0 || value instanceof Long count64 && count64 >= 0;
            case "tierLevel" -> value instanceof Integer tier && tier >= 1 && tier <= 4;
            case "refundedPointsTotal" -> value instanceof Long total && total >= 0;
            default -> validState(key, name);
        };
    }

    /** 仅匹配允许公开留存的状态名，不调用业务枚举的自定义序列化方法。 */
    private static boolean validState(String key, Object name) {
        return switch (key) {
            case "publishStatus", "complianceStatus", "availabilityStatus" ->
                named(name, "DRAFT", "PUBLISHED", "UNPUBLISHED", "PENDING", "VERIFIED", "REVOKED",
                        "OPEN", "RESTING", "UNKNOWN");
            case "accountStatus" -> named(name, "ACTIVE", "SUSPENDED");
            case "provider" -> named(name, "TELEGRAM");
            case "adjustmentKind" -> named(name, "POINTS", "REPUTATION");
            case "direction" -> named(name, "CREDIT", "DEBIT");
            case "jobStatus" -> named(name, "PENDING", "PROCESSING", "SUCCEEDED", "FAILED");
            case "auctionStatus" -> named(name, "SCHEDULED", "ACTIVE", "SETTLED", "CANCELLED");
            default -> false;
        };
    }

    /** 排序审计仅保留稳定标识、序号与读到的版本，避免序列化命令上的其他属性。 */
    private static Map<String, ?> orderDetail(Object value) {
        if (!(value instanceof VersionedOrder<?> order) || order.sortOrder() < 0 || order.expectedVersion() < 0) {
            throw rejected();
        }
        if (order.key() instanceof UUID id) {
            return Map.of("id", id, "sortOrder", order.sortOrder(), "expectedVersion", order.expectedVersion());
        }
        return Map.of("code", city(order.key()), "sortOrder", order.sortOrder(), "expectedVersion",
                order.expectedVersion());
    }

    private static IllegalArgumentException rejected() {
        return new IllegalArgumentException("审计详情字段未获准留存");
    }

    private static boolean named(Object name, String... allowed) {
        return name instanceof String && Set.of(allowed).contains(name);
    }

    private static String city(Object value) {
        return switch (value) {
            case CityCode code -> code.value();
            case String code -> new CityCode(code).value();
            case null, default -> throw rejected();
        };
    }

    private static boolean date(Object value) {
        if (value instanceof LocalDate) {
            return true;
        }
        if (!(value instanceof String text)) {
            return false;
        }
        try {
            return LocalDate.parse(text).toString().equals(text);
        } catch (DateTimeParseException invalid) {
            return false;
        }
    }
}
