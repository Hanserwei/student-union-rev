package com.studentunion.media.audit;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;

/** 记录私有凭证的授权结果，令牌、对象键和文件内容均不进入访问流水。 */
@Component
public class EvidenceAuditLog {

    private final JdbcClient jdbc;
    private final Clock clock;

    EvidenceAuditLog(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** 允许记录与相应写入在同一事务提交，回滚的操作不形成成功审计。 */
    public void granted(String action, UUID assetId, @Nullable UUID reportId, CurrentUser actor, CityCode city) {
        write(action, assetId, reportId, actor, city, true, "权限校验通过");
    }

    /** 独立提交拒绝记录，使外层业务事务随后抛 403 时仍能追溯尝试。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void denied(String action, @Nullable UUID assetId, UUID reportId, CurrentUser actor,
            @Nullable CityCode city, String reason) {
        write(action, assetId, reportId, actor, city, false, reason);
    }

    private void write(String action, @Nullable UUID assetId, @Nullable UUID reportId, CurrentUser actor,
            @Nullable CityCode city, boolean granted, String reason) {
        String roles = actor.roles().stream().map(Enum::name).sorted().collect(Collectors.joining(","));
        jdbc.sql("""
                INSERT INTO media_access_audit_log
                    (id, asset_id, report_id, actor_user_id, actor_roles, city_code,
                     action, granted, reason, trace_id, occurred_at)
                VALUES (:id, :asset, :report, :actor, string_to_array(:roles, ','), :city,
                        :action, :granted, :reason, :trace, :now)
                """).param("id", UUID.randomUUID()).param("asset", assetId).param("report", reportId)
                .param("actor", actor.principalId() == null ? null : UUID.fromString(actor.principalId()))
                .param("roles", roles).param("city", city == null ? null : city.value()).param("action", action)
                .param("granted", granted).param("reason", reason)
                .param("trace", Objects.requireNonNullElseGet(MDC.get("requestId"), () -> UUID.randomUUID().toString()))
                .param("now", Timestamp.from(clock.instant())).update();
    }
}
