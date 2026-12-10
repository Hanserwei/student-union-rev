package com.studentunion.identity.application.profile;

import java.sql.Timestamp;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.identity.application.favorite.FavoriteService;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.jdbc.JdbcListQuery;

/** 本人资料和邀请读取用例。调用方必须从服务端认证主体取得账号标识。 */
@Service
public class AccountQueries {
    private final JdbcClient jdbc;
    private final FavoriteService favorites;
    AccountQueries(JdbcClient jdbc, FavoriteService favorites) {
        this.jdbc = jdbc;
        this.favorites = favorites;
    }

    /** 用于成功认证后的基础响应，隔离凭据表与审核数据。 */
    public AccountSummary summary(UUID userId) {
        return jdbc.sql("SELECT id AS user_id, username, display_name, avatar_url FROM user_account WHERE id = ?")
                .param(userId).query(AccountSummary.class).single();
    }

    /** 获取本人当前角色、绑定与有效收藏数。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public MyAccount me(UUID userId) {
        AccountSummary user = summary(userId);
        Set<ActorRole> roles = Set.copyOf(jdbc.sql("SELECT role FROM user_role WHERE user_id = ?")
                .param(userId).query((rs, i) -> ActorRole.valueOf(rs.getString(1))).list());
        TelegramBindingView telegram = jdbc.sql("""
                SELECT external_username, external_display_name, external_avatar_url, verified_at
                FROM external_identity WHERE user_id = ? AND provider = 'TELEGRAM'
                """).param(userId).query((rs, i) -> new TelegramBindingView(true, rs.getString(1), rs.getString(2),
                rs.getString(3), rs.getTimestamp(4).toInstant())).optional()
                .orElse(new TelegramBindingView(false, null, null, null, null));
        return new MyAccount(userId, user.username(), user.displayName(), user.avatarUrl(), roles, inviteCode(userId),
                telegram, favorites.count(userId));
    }

    /** 返回同一数据库快照内的生效数、待绑定数及当前页。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public MyInvites invites(UUID owner, PageQuery page) {
        Counts counts = jdbc.sql("""
                SELECT count(*) FILTER (WHERE status = 'QUALIFIED'), count(*) FILTER (WHERE status = 'PENDING_TELEGRAM_BINDING')
                FROM user_referral WHERE inviter_user_id = ?
                """).param(owner).query((rs, i) -> new Counts(rs.getLong(1), rs.getLong(2))).single();
        JdbcListQuery query = new JdbcListQuery("""
                FROM user_referral r JOIN user_account a ON a.id = r.invitee_user_id
                LEFT JOIN external_identity e ON e.user_id = a.id AND e.provider = 'TELEGRAM'
                WHERE r.inviter_user_id = :owner
                """, "r.created_at DESC, r.id DESC", sql -> jdbc.sql(sql).param("owner", owner));
        List<InviteRecord> rows = query.page("""
                left(a.display_name, 1) || '***', (e.id IS NOT NULL), r.created_at, r.qualified_at
                """, page).query((rs, i) -> {
            Timestamp qualified = rs.getTimestamp(4);
            return new InviteRecord(rs.getString(1), rs.getBoolean(2), rs.getTimestamp(3).toInstant(),
                    qualified == null ? null : qualified.toInstant());
        }).list();
        return new MyInvites(inviteCode(owner), counts.qualified(), counts.pending(),
                new PageResult<>(rows, page, counts.qualified() + counts.pending()));
    }

    private String inviteCode(UUID userId) {
        return jdbc.sql("SELECT invite_code FROM user_account WHERE id = ?").param(userId).query(String.class).single();
    }

    /**
     * 同一读快照中当前邀请人的生效和待生效邀请数。
     *
     * @param qualified 当前邀请人已生效的邀请关系数
     * @param pending 当前邀请人仍等待 Telegram 绑定的邀请关系数
     */
    private record Counts(long qualified, long pending) {}
}
