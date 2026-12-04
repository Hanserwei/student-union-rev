package com.studentunion.identity.application.telegram;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.security.OpaqueTokens;

/** 已验证回调和一次性回流凭据的存取。登录与绑定共享同一个重放保护域。 */
@Service
public class TelegramProofs {
    private final JdbcClient jdbc;
    private final TelegramAuthVerifier verifier;
    private final Clock clock;

    TelegramProofs(JdbcClient jdbc, TelegramAuthVerifier verifier, Clock clock) {
        this.jdbc = jdbc;
        this.verifier = verifier;
        this.clock = clock;
    }

    /** 唯一插入使并发消费只有一次成功。即使后续绑定冲突，该回调也已被使用。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public TelegramProfile verifyOnce(Map<String, String> payload) {
        VerifiedTelegram proof = verifier.verify(payload);
        jdbc.sql("DELETE FROM telegram_auth_replay_guard WHERE expires_at < ?").param(Timestamp.from(clock.instant().minusSeconds(1))).update();
        int inserted = jdbc.sql("""
                INSERT INTO telegram_auth_replay_guard(payload_hash,external_user_id,auth_date,expires_at)
                VALUES(?,?,?,?) ON CONFLICT DO NOTHING
                """).params(proof.payloadHash(), proof.profile().externalUserId(), Timestamp.from(proof.profile().authDate()),
                        Timestamp.from(proof.expiresAt())).update();
        if (inserted == 0) {
            throw new BusinessException("Telegram 授权已使用");
        }
        return proof.profile();
    }

    /** 为首次 Telegram 登录签发 15 分钟有效的注册令牌，数据库仅持有摘要。 */
    public String issuePending(TelegramProfile profile) {
        String raw = OpaqueTokens.generate();
        Instant now = clock.instant();
        jdbc.sql("""
                INSERT INTO telegram_pending_binding(id,token_hash,external_user_id,external_username,
                    external_display_name,external_avatar_url,photo_auth_date,expires_at,created_at) VALUES(?,?,?,?,?,?,?,?,?)
                """).params(UUID.randomUUID(), OpaqueTokens.hash(raw), profile.externalUserId(), profile.username(),
                        profile.displayName(), profile.avatarUrl(), Timestamp.from(profile.authDate()),
                        Timestamp.from(now.plus(Duration.ofMinutes(15))), Timestamp.from(now)).update();
        return raw;
    }

    /** 在注册事务内原子认领令牌。注册回滚时允许同一有效令牌重新提交。 */
    public TelegramProfile consume(String raw) {
        return jdbc.sql("""
                UPDATE telegram_pending_binding SET consumed_at=:now
                WHERE token_hash=:hash AND consumed_at IS NULL AND expires_at>:now
                RETURNING external_user_id, external_username, external_display_name, external_avatar_url,
                    coalesce(photo_auth_date, date_trunc('second', created_at))
                """).param("now", Timestamp.from(clock.instant())).param("hash", OpaqueTokens.hash(raw))
                .query((rs, row) -> new TelegramProfile(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getTimestamp(5).toInstant()))
                .optional().orElseThrow(() -> new BusinessException("注册绑定凭据无效或已过期"));
    }
}
