package com.studentunion.identity.infrastructure;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;

/** 单条查询同时读取绑定、账号状态及角色，避免角色变更时拼接不同快照的权限。 */
@Repository
class JdbcTelegramOperatorLookup implements TelegramOperatorLookup {
    private static final String ACTIVE_BINDINGS = """
            FROM external_identity e
            JOIN user_account a ON a.id = e.user_id
            JOIN user_role r ON r.user_id = a.id
            WHERE e.provider = 'TELEGRAM' AND a.status = 'ACTIVE'
            """;

    private static final String RECIPIENT_ROLE = """
            AND (r.role = :admin OR (r.role = :reviewer AND EXISTS (
                SELECT 1 FROM reviewer_city_grant g WHERE g.user_id = a.id AND g.city_code = :city
            )))
            """;

    private final JdbcClient jdbc;

    JdbcTelegramOperatorLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<TelegramOperator> findActiveOperator(long telegramUserId) {
        return jdbc.sql("SELECT a.id, a.username, a.display_name, r.role " + ACTIVE_BINDINGS
                + " AND e.external_user_id = :id")
                .param("id", Long.toString(telegramUserId))
                .query(rs -> {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    UUID id = rs.getObject("id", UUID.class);
                    String username = rs.getString("username");
                    String displayName = rs.getString("display_name");
                    EnumSet<ActorRole> roles = EnumSet.noneOf(ActorRole.class);
                    do {
                        roles.add(ActorRole.valueOf(rs.getString("role")));
                    } while (rs.next());

                    if (!roles.contains(ActorRole.ADMIN) && !roles.contains(ActorRole.REVIEWER)) {
                        return Optional.empty();
                    }
                    return Optional.of(new TelegramOperator(id, username, displayName,
                            new CurrentUser(id.toString(), roles), telegramUserId));
                });
    }

    @Override
    public List<Long> activeAdminTelegramUserIds() {
        return recipients(null);
    }

    @Override
    public List<Long> activeReviewerTelegramUserIds(CityCode city) {
        return recipients(city);
    }

    @Override
    public boolean canNotify(long telegramUserId, @Nullable CityCode city) {
        String sql = "SELECT EXISTS (SELECT 1 " + ACTIVE_BINDINGS + " AND e.external_user_id = :id "
                + RECIPIENT_ROLE + ")";
        return bindRoles(sql, city).param("id", Long.toString(telegramUserId)).query(Boolean.class).single();
    }

    /** 旧绑定允许 20 位数字，先用 numeric 过滤超出 long 的值，避免单条异常记录中断整批通知。 */
    private List<Long> recipients(@Nullable CityCode city) {
        String sql = "SELECT DISTINCT CAST(e.external_user_id AS numeric) AS telegram_id " + ACTIVE_BINDINGS
                + " AND CAST(e.external_user_id AS numeric) <= :maximum " + RECIPIENT_ROLE + " ORDER BY telegram_id";
        return bindRoles(sql, city).param("maximum", Long.MAX_VALUE).query(Long.class).list();
    }

    private JdbcClient.StatementSpec bindRoles(String sql, @Nullable CityCode city) {
        return jdbc.sql(sql)
                .param("admin", ActorRole.ADMIN.roleName())
                .param("reviewer", ActorRole.REVIEWER.roleName())
                .param("city", city == null ? null : city.value());
    }
}
