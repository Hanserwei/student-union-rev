package com.studentunion.identity.application.session;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.OpaqueTokens;

/** 管理服务端不透明令牌。数据库查询始终以摘要为键，并即时验证账号状态、角色和吊销时间。 */
@Service
public class SessionService {
    private final JdbcClient jdbc;
    private final Clock clock;
    private final IdentitySessionProperties properties;

    SessionService(JdbcClient jdbc, Clock clock, IdentitySessionProperties properties) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.properties = properties;
    }

    /** 每次成功认证签发独立的高熵令牌，明文只交给 Cookie 写出端。 */
    @Transactional
    public String issue(UUID userId, ClientContext client) {
        String raw = OpaqueTokens.generate();
        Instant now = clock.instant();
        // 与治理事务的账号排他锁互斥。停用提交后的登录会重新检查 ACTIVE，旧会话不会在恢复后复活。
        int created = jdbc.sql("""
                INSERT INTO user_session(id,user_id,token_hash,created_at,last_seen_at,expires_at,user_agent,ip_address)
                SELECT ?, a.id, ?, ?, ?, ?, ?, ? FROM user_account a WHERE a.id=? AND a.status='ACTIVE' FOR SHARE OF a
                """).params(UUID.randomUUID(), OpaqueTokens.hash(raw), Timestamp.from(now), Timestamp.from(now),
                        Timestamp.from(now.plus(properties.lifetime())),
                        client.userAgent(), client.clientIp(), userId).update();
        if (created == 0) {
            throw new BadCredentialsException("无法认证账号");
        }
        return raw;
    }

    /** 无效、过期、吊销或账号已停用时返回空，供公开路由继续以游客身份执行。 */
    @Transactional
    public Optional<CurrentUser> resolve(String raw) {
        if (!raw.matches("[A-Za-z0-9_-]{43}")) {
            return Optional.empty();
        }
        // 在同一条语句中判定有效性并记录活动时间，避免吊销与角色读取之间存在无条件续期窗口。
        List<SessionRole> rows = jdbc.sql("""
                WITH valid AS (
                    UPDATE user_session s SET last_seen_at=:now FROM user_account a
                    WHERE s.user_id=a.id AND a.status='ACTIVE' AND s.token_hash=:hash
                      AND s.revoked_at IS NULL AND s.expires_at>:now
                    RETURNING s.user_id)
                SELECT v.user_id, r.role FROM valid v JOIN user_role r ON v.user_id=r.user_id
                """).param("now", Timestamp.from(clock.instant())).param("hash", OpaqueTokens.hash(raw))
                .query((rs, i) -> new SessionRole(rs.getObject("user_id", UUID.class),
                        ActorRole.valueOf(rs.getString("role")))).list();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Set<ActorRole> roles = rows.stream().map(SessionRole::role).collect(Collectors.toUnmodifiableSet());
        return Optional.of(new CurrentUser(rows.getFirst().userId().toString(), roles));
    }

    /**
     * 改密持有账号排他锁时复核本次请求的会话归属，保留该设备并吊销其他有效会话。
     * @throws BadCredentialsException 认证后、取得账号锁前当前会话已被登出或失效
     */
    @Transactional
    public void revokeOtherDevices(UUID userId, String currentToken) {
        if (resolve(currentToken).filter(actor -> userId.toString().equals(actor.principalId())).isEmpty()) {
            throw new BadCredentialsException("当前会话已失效");
        }
        jdbc.sql("""
                UPDATE user_session SET revoked_at=:now WHERE user_id=:user AND token_hash<>:current
                  AND revoked_at IS NULL AND expires_at>:now
                """).param("now", Timestamp.from(clock.instant())).param("user", userId)
                .param("current", OpaqueTokens.hash(currentToken)).update();
    }

    /** 吊销请求所持的会话，重复清理不会修改首次吊销时间。 */
    @Transactional
    public void revoke(UUID userId, String raw) {
        jdbc.sql("UPDATE user_session SET revoked_at=? WHERE user_id=? AND token_hash=? AND revoked_at IS NULL")
                .params(Timestamp.from(clock.instant()), userId, OpaqueTokens.hash(raw)).update();
    }

    /**
     * 一次会话认证查询返回的账号与授权角色行。
     *
     * @param userId 被当前有效会话认证的站内账号 UUID
     * @param role 该账号当前持有的一项角色，与同账号的其余行合并建立主体
     */
    private record SessionRole(UUID userId, ActorRole role) {}
}
