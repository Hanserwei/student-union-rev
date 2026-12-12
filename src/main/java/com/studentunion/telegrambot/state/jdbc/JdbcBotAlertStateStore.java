package com.studentunion.telegrambot.state.jdbc;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.state.BotAlert;
import com.studentunion.telegrambot.state.BotAlertClaim;
import com.studentunion.telegrambot.state.BotAlertStateStore;

/** 通知资格通过条件 UPSERT 独占领取，指纹变化和恢复后复发不受上一次冷却约束。 */
@Repository
class JdbcBotAlertStateStore implements BotAlertStateStore {
    private final JdbcClient jdbc;
    private final Clock clock;
    private final Duration cooldown;

    JdbcBotAlertStateStore(JdbcClient jdbc, Clock clock, TelegramBotProperties properties) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.cooldown = properties.healthAlerts().cooldown();
    }

    @Override
    public Optional<BotAlertClaim> claim(BotAlert alert) {
        Instant now = clock.instant();
        // 旧租约到期后继承已送达名单。恢复、指纹变化或完整冷却结束时开始新一轮。
        return jdbc.sql("""
                INSERT INTO telegram_bot_alert_state AS a
                    (alert_key, last_fingerprint, generation, lease_until)
                VALUES (:key, :fingerprint, :generation, :lease)
                ON CONFLICT (alert_key) DO UPDATE SET
                    generation = EXCLUDED.generation, lease_until = EXCLUDED.lease_until,
                    last_fingerprint = EXCLUDED.last_fingerprint, resolved_at = NULL,
                    delivered = CASE WHEN a.resolved_at IS NULL AND a.last_fingerprint = EXCLUDED.last_fingerprint
                        AND a.last_notified_at > :cutoff THEN a.delivered ELSE '{}'::bigint[] END,
                    last_notified_at = CASE WHEN a.resolved_at IS NULL AND a.last_fingerprint = EXCLUDED.last_fingerprint
                        AND a.last_notified_at > :cutoff THEN a.last_notified_at END
                WHERE a.resolved_at IS NOT NULL OR a.last_fingerprint <> EXCLUDED.last_fingerprint
                    OR a.lease_until <= :now
                    OR (a.lease_until IS NULL AND (a.last_notified_at IS NULL OR a.last_notified_at <= :cutoff))
                RETURNING alert_key, last_fingerprint, generation, delivered
                """)
                .param("key", alert.key()).param("fingerprint", alert.fingerprint())
                .param("generation", UUID.randomUUID()).param("lease", Timestamp.from(now.plusSeconds(45)))
                .param("now", Timestamp.from(now)).param("cutoff", Timestamp.from(now.minus(cooldown)))
                .query(JdbcBotAlertStateStore::map).optional();
    }

    @Override
    public Optional<BotAlertClaim> findActive(String key) {
        return jdbc.sql("""
                SELECT alert_key, last_fingerprint, generation, delivered FROM telegram_bot_alert_state
                WHERE alert_key = ? AND resolved_at IS NULL
                """).param(key).query(JdbcBotAlertStateStore::map).optional();
    }

    @Override
    public boolean resolve(BotAlertClaim claim) {
        return jdbc.sql("""
                UPDATE telegram_bot_alert_state SET resolved_at = ?, lease_until = NULL, delivered = '{}'
                WHERE alert_key = ? AND generation = ? AND resolved_at IS NULL
                """).params(Timestamp.from(clock.instant()), claim.alert().key(), claim.generation()).update() == 1;
    }

    @Override
    public boolean renew(BotAlertClaim claim) {
        return jdbc.sql("""
                UPDATE telegram_bot_alert_state SET lease_until = ?
                WHERE alert_key = ? AND generation = ? AND resolved_at IS NULL
                """).params(Timestamp.from(clock.instant().plusSeconds(45)), claim.alert().key(), claim.generation())
                .update() == 1;
    }

    @Override
    public void delivered(BotAlertClaim claim, long recipient) {
        jdbc.sql("""
                UPDATE telegram_bot_alert_state SET last_notified_at = coalesce(last_notified_at, ?),
                    delivered = array_append(delivered, ?)
                WHERE alert_key = ? AND generation = ? AND resolved_at IS NULL
                """).params(Timestamp.from(clock.instant()), recipient, claim.alert().key(), claim.generation())
                .update();
    }

    @Override
    public void complete(BotAlertClaim claim, Duration retryAfter) {
        jdbc.sql("""
                UPDATE telegram_bot_alert_state SET lease_until = ?
                WHERE alert_key = ? AND generation = ? AND resolved_at IS NULL
                """).param(retryAfter.isZero() ? null : Timestamp.from(clock.instant().plus(retryAfter)))
                .param(claim.alert().key()).param(claim.generation()).update();
    }

    private static BotAlertClaim map(ResultSet rs, int row) throws SQLException {
        return new BotAlertClaim(new BotAlert(rs.getString("alert_key"), rs.getString("last_fingerprint")),
                rs.getObject("generation", UUID.class), Set.of((Long[]) rs.getArray("delivered").getArray()));
    }
}
