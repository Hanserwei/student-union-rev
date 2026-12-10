package com.studentunion.identity.infrastructure.admin;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.identity.application.admin.view.AdminReferralEntry;
import com.studentunion.identity.application.admin.view.AdminTelegramBinding;
import com.studentunion.identity.application.admin.view.AdminUserDetail;
import com.studentunion.identity.application.admin.view.AdminUserStats;
import com.studentunion.identity.application.admin.view.AdminUserSummary;
import com.studentunion.identity.domain.account.AccountStatus;
import com.studentunion.identity.domain.referral.ReferralStatus;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.JdbcListQuery;

/** 后台分页和计数共享可重复读快照；显式挑选可见字段，凭据和会话摘要从不进入投影。 */
@Repository
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminIdentityReader {
    private static final String ACCOUNTS = """
             FROM user_account a LEFT JOIN external_identity e ON e.user_id = a.id AND e.provider = 'TELEGRAM'
            """;
    private static final String USER_FILTER = """
             WHERE (CAST(:status AS text) IS NULL OR a.status = :status)
               AND (CAST(:bound AS boolean) IS NULL OR (e.id IS NOT NULL) = :bound)
               AND (CAST(:role AS text) IS NULL OR EXISTS(
                    SELECT 1 FROM user_role r WHERE r.user_id = a.id AND r.role = :role))
               AND (CAST(:city AS text) IS NULL OR EXISTS(
                    SELECT 1 FROM reviewer_city_grant g JOIN user_role r ON r.user_id = g.user_id AND r.role = 'REVIEWER'
                    WHERE g.city_code = :city AND g.user_id = a.id))
               AND (CAST(:q AS text) IS NULL OR strpos(lower(a.username), lower(:q)) > 0
                    OR strpos(lower(a.display_name), lower(:q)) > 0 OR strpos(lower(a.invite_code), lower(:q)) > 0
                    OR strpos(e.external_user_id, :q) > 0)
            """;
    private static final String SUMMARY = """
            a.id, a.username, a.display_name, a.invite_code, a.status, a.version, a.created_at,
                   e.id IS NOT NULL AS telegram_bound,
                   ARRAY(SELECT r.role FROM user_role r WHERE r.user_id = a.id ORDER BY r.role) AS roles
            """;
    private static final String REFERRALS = """
             FROM user_referral r
             JOIN user_account inviter ON inviter.id = r.inviter_user_id
             JOIN user_account invitee ON invitee.id = r.invitee_user_id
             WHERE (CAST(:inviter AS uuid) IS NULL OR r.inviter_user_id = :inviter)
               AND (CAST(:invitee AS uuid) IS NULL OR r.invitee_user_id = :invitee)
               AND (CAST(:status AS text) IS NULL OR r.status = :status)
               AND (CAST(:q AS text) IS NULL OR strpos(lower(inviter.username), lower(:q)) > 0
                    OR strpos(lower(inviter.display_name), lower(:q)) > 0 OR strpos(lower(invitee.username), lower(:q)) > 0
                    OR strpos(lower(invitee.display_name), lower(:q)) > 0 OR strpos(lower(r.invite_code_used), lower(:q)) > 0)
            """;
    private final JdbcClient jdbc;
    private final Clock clock;

    AdminIdentityReader(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** 分别聚合账号、角色、第三方绑定及邀请，防止多角色或多次邀请放大账号数。 */
    public AdminUserStats stats() {
        Instant now = clock.instant();
        return jdbc.sql("""
                SELECT accounts.*, roles.*, referrals.*,
                       (SELECT count(*) FROM external_identity WHERE provider = 'TELEGRAM') AS telegram_bound_users
                FROM (SELECT count(*) AS total_users,
                             count(*) FILTER (WHERE status = 'ACTIVE') AS active_users,
                             count(*) FILTER (WHERE status = 'SUSPENDED') AS suspended_users,
                             count(*) FILTER (WHERE created_at BETWEEN :since AND :now) AS new_users_last24h
                      FROM user_account) accounts
                CROSS JOIN (SELECT count(*) FILTER (WHERE role = :reviewer) AS reviewer_count,
                                   count(*) FILTER (WHERE role = :admin) AS admin_count
                            FROM user_role) roles
                CROSS JOIN (SELECT count(*) FILTER (WHERE status = 'QUALIFIED') AS qualified_referrals,
                                   count(*) FILTER (WHERE status = 'PENDING_TELEGRAM_BINDING') AS pending_referrals
                            FROM user_referral) referrals
                """).param("now", Timestamp.from(now)).param("since", Timestamp.from(now.minus(Duration.ofDays(1))))
                .param("reviewer", ActorRole.REVIEWER.roleName()).param("admin", ActorRole.ADMIN.roleName())
                .query(AdminUserStats.class).single();
    }

    /** 在同一组筛选条件下返回总数与当前页，普通文本搜索按字面匹配而非 LIKE 通配模式。 */
    public PageResult<AdminUserSummary> users(@Nullable String q, @Nullable AccountStatus status,
            @Nullable ActorRole role, @Nullable Boolean telegramBound, @Nullable CityCode reviewCity, PageQuery page) {
        JdbcListQuery query = usersQuery(q, status, role, telegramBound, reviewCity);
        List<AdminUserSummary> rows = query.page(SUMMARY, page).query((rs, row) -> summary(rs)).list();
        return new PageResult<>(rows, page, query.count());
    }

    /** 治理摘要只暴露站内身份、权限及绑定状态；外部标识与邀请码仅可参与筛选。 */
    public JdbcClient.StatementSpec exportUsers(@Nullable String q, @Nullable AccountStatus status,
            @Nullable ActorRole role, @Nullable Boolean telegramBound, @Nullable CityCode reviewCity, int limit) {
        return usersQuery(q, status, role, telegramBound, reviewCity).first("""
                a.id AS user_id, a.username, a.display_name, a.status,
                ARRAY_TO_STRING(ARRAY(SELECT r.role FROM user_role r WHERE r.user_id = a.id ORDER BY r.role), ',') AS roles,
                e.id IS NOT NULL AS telegram_bound, a.version, a.created_at AS created_at_utc
                """, limit);
    }

    /** 读取后台可见的绑定、授权及账号统计，找不到目标账号返回 404。 */
    public AdminUserDetail detail(UUID id) {
        String sql = "SELECT " + SUMMARY + """
                , a.avatar_url, a.modified_at, e.external_user_id, e.external_username, e.external_display_name, e.verified_at,
                ARRAY(SELECT g.city_code::text FROM reviewer_city_grant g WHERE g.user_id = a.id ORDER BY g.city_code) AS cities,
                (SELECT count(*) FROM user_session s WHERE s.user_id = a.id AND s.revoked_at IS NULL
                    AND s.expires_at > :now AND a.status = 'ACTIVE') AS sessions,
                (SELECT count(*) FROM user_referral r WHERE r.inviter_user_id = a.id AND r.status = 'QUALIFIED') AS referrals,
                (SELECT count(*) FROM user_favorite f WHERE f.user_id = a.id) AS favorites
                """ + ACCOUNTS + " WHERE a.id = :id";
        return jdbc.sql(sql).param("id", id).param("now", Timestamp.from(clock.instant()))
                .query((rs, row) -> detail(rs)).optional()
                .orElseThrow(() -> new ResourceNotFoundException("账号不存在"));
    }

    /** 按双端账号名称或注册时使用的邀请码做字面子串检索，与明确的会员、状态条件取交集。 */
    public PageResult<AdminReferralEntry> referrals(@Nullable UUID inviter, @Nullable UUID invitee,
            @Nullable ReferralStatus status, @Nullable String q, PageQuery page) {
        JdbcListQuery query = referralsQuery(inviter, invitee, status, q);
        List<AdminReferralEntry> rows = query.page("""
                r.id, r.inviter_user_id, r.invitee_user_id, r.invite_code_used, r.status, r.created_at, r.qualified_at,
                inviter.username AS inviter_username, inviter.display_name AS inviter_display_name,
                invitee.username AS invitee_username, invitee.display_name AS invitee_display_name
                """, page).query(AdminReferralEntry.class).list();
        return new PageResult<>(rows, page, query.count());
    }

    /** 导出邀请双方的站内归属和资格变化时间。 */
    public JdbcClient.StatementSpec exportReferrals(@Nullable UUID inviter, @Nullable UUID invitee,
            @Nullable ReferralStatus status, @Nullable String q, int limit) {
        return referralsQuery(inviter, invitee, status, q).first("""
                r.id, r.inviter_user_id, inviter.username AS inviter_username, inviter.display_name AS inviter_display_name,
                r.invitee_user_id, invitee.username AS invitee_username, invitee.display_name AS invitee_display_name,
                r.status, r.created_at AS created_at_utc, r.qualified_at AS qualified_at_utc
                """, limit);
    }

    private JdbcListQuery usersQuery(@Nullable String q, @Nullable AccountStatus status,
            @Nullable ActorRole role, @Nullable Boolean bound, @Nullable CityCode reviewCity) {
        return new JdbcListQuery(ACCOUNTS + USER_FILTER, "a.created_at DESC, a.id DESC", sql -> jdbc.sql(sql)
                .param("q", q == null ? null : q.strip()).param("bound", bound)
                .param("city", reviewCity == null ? null : reviewCity.value())
                .param("status", status == null ? null : status.name())
                .param("role", role == null ? null : role.name()));
    }

    private JdbcListQuery referralsQuery(@Nullable UUID inviter, @Nullable UUID invitee,
            @Nullable ReferralStatus status, @Nullable String q) {
        return new JdbcListQuery(REFERRALS, "r.created_at DESC, r.id DESC", sql -> jdbc.sql(sql)
                .param("inviter", inviter).param("invitee", invitee).param("q", q == null ? null : q.strip())
                .param("status", status == null ? null : status.name()));
    }

    private static AdminUserSummary summary(ResultSet rs) throws SQLException {
        String[] roles = (String[]) rs.getArray("roles").getArray();
        return new AdminUserSummary(rs.getObject("id", UUID.class), rs.getString("username"),
                rs.getString("display_name"),
                rs.getString("invite_code"), AccountStatus.valueOf(rs.getString("status")),
                Arrays.stream(roles).map(ActorRole::valueOf).collect(Collectors.toUnmodifiableSet()),
                rs.getBoolean("telegram_bound"), rs.getLong("version"), rs.getTimestamp("created_at").toInstant());
    }

    private static AdminUserDetail detail(ResultSet rs) throws SQLException {
        AdminUserSummary user = summary(rs);
        Timestamp verified = rs.getTimestamp("verified_at");
        AdminTelegramBinding telegram = new AdminTelegramBinding(user.telegramBound(), rs.getString("external_user_id"),
                rs.getString("external_username"), rs.getString("external_display_name"),
                verified == null ? null : verified.toInstant());
        return new AdminUserDetail(
                user.userId(),
                user.username(),
                user.displayName(),
                rs.getString("avatar_url"),
                user.inviteCode(),

                user.status(),
                user.roles(),
                Set.of((String[]) rs.getArray("cities").getArray()),
                telegram,

                rs.getLong("sessions"),
                rs.getLong("referrals"),
                rs.getLong("favorites"),

                user.version(),
                user.createdAt(),
                rs.getTimestamp("modified_at").toInstant());
    }
}
