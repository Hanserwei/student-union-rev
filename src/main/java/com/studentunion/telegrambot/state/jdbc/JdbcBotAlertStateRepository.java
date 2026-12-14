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
import com.studentunion.telegrambot.notification.alert.BotAlert;
import com.studentunion.telegrambot.notification.alert.BotAlertClaim;
import com.studentunion.telegrambot.notification.alert.BotAlertState;
import com.studentunion.telegrambot.notification.alert.BotAlertStateRepository;

/** 认领和恢复共用代次检查，慢实例不得用旧样本替换新租约或撤销已经提交的恢复。 */
@Repository
class JdbcBotAlertStateRepository implements BotAlertStateRepository {
    private final JdbcClient jdbc;
    private final Clock clock;
    private final Duration cooldown;

    JdbcBotAlertStateRepository(JdbcClient jdbc, Clock clock, TelegramBotProperties properties) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.cooldown = properties.healthAlerts().cooldown();
    }

    @Override
    public Optional<BotAlertState> snapshot(String key) {
        return jdbc.sql("""
                SELECT last_fingerprint, generation, resolved_at IS NOT NULL AS resolved
                FROM telegram_bot_alert_state WHERE alert_key = ?
                """).param(key)
                .query((rs, row) -> new BotAlertState(new BotAlert(key, rs.getString("last_fingerprint")),
                        rs.getObject("generation", UUID.class), rs.getBoolean("resolved")))
                .optional();
    }

    /** 首次采样只能插入。已存在的记录按观察代次更新，过期租约在冷却期内补投时继承送达名单。 */
    @Override
    public Optional<BotAlertClaim> claim(BotAlert alert, Optional<BotAlertState> previous) {
        Instant now = clock.instant();
        Timestamp lease = Timestamp.from(now.plusSeconds(45));
        if (previous.isEmpty()) {
            return jdbc.sql("""
                    INSERT INTO telegram_bot_alert_state (alert_key, last_fingerprint, lease_until)
                    VALUES (?, ?, ?) ON CONFLICT (alert_key) DO NOTHING
                    RETURNING alert_key, last_fingerprint, generation, delivered
                    """).params(alert.key(), alert.fingerprint(), lease).query(JdbcBotAlertStateRepository::map)
                    .optional();
        }
        BotAlertState observed = previous.orElseThrow();
        return jdbc.sql("""
                UPDATE telegram_bot_alert_state SET
                    generation = gen_random_uuid(), lease_until = :lease,
                    last_fingerprint = :fingerprint, resolved_at = NULL,
                    delivered = CASE WHEN resolved_at IS NULL AND last_fingerprint = :fingerprint
                        AND last_notified_at > :cutoff THEN delivered ELSE '{}'::bigint[] END,
                    last_notified_at = CASE WHEN resolved_at IS NULL AND last_fingerprint = :fingerprint
                        AND last_notified_at > :cutoff THEN last_notified_at END
                WHERE alert_key = :key AND generation = :expected AND (resolved_at IS NOT NULL) = :resolved
                  AND (resolved_at IS NOT NULL OR last_fingerprint <> :fingerprint
                       OR lease_until <= :now
                       OR (lease_until IS NULL AND (last_notified_at IS NULL OR last_notified_at <= :cutoff)))
                RETURNING alert_key, last_fingerprint, generation, delivered
                """).param("key", alert.key()).param("fingerprint", alert.fingerprint())
                .param("expected", observed.generation()).param("resolved", observed.resolved())
                .param("lease", lease).param("now", Timestamp.from(now))
                .param("cutoff", Timestamp.from(now.minus(cooldown)))
                .query(JdbcBotAlertStateRepository::map).optional();
    }

    @Override
    public boolean resolve(BotAlertState previous) {
        return jdbc.sql("""
                UPDATE telegram_bot_alert_state
                SET generation = gen_random_uuid(), resolved_at = ?, lease_until = NULL, delivered = '{}'
                WHERE alert_key = ? AND generation = ? AND resolved_at IS NULL
                """).params(Timestamp.from(clock.instant()), previous.alert().key(), previous.generation())
                .update() == 1;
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
