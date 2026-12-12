package com.studentunion.telegrambot.state.jdbc;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.state.BotAlert;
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
    public boolean claim(BotAlert alert) {
        Instant now = clock.instant();
        return jdbc.sql("""
                INSERT INTO telegram_bot_alert_state AS a (alert_key, last_fingerprint, last_notified_at)
                VALUES (:key, :fingerprint, :now)
                ON CONFLICT (alert_key) DO UPDATE SET last_fingerprint = EXCLUDED.last_fingerprint,
                    last_notified_at = EXCLUDED.last_notified_at, resolved_at = NULL
                WHERE a.resolved_at IS NOT NULL OR a.last_fingerprint <> EXCLUDED.last_fingerprint
                    OR a.last_notified_at <= :cutoff
                """)
                .param("key", alert.key())
                .param("fingerprint", alert.fingerprint())
                .param("now", Timestamp.from(now))
                .param("cutoff", Timestamp.from(now.minus(cooldown))).update() == 1;
    }

    @Override
    public Optional<BotAlert> findActive(String key) {
        return jdbc.sql("""
                SELECT last_fingerprint FROM telegram_bot_alert_state
                WHERE alert_key = :key AND resolved_at IS NULL
                """)
                .param("key", key)
                .query((rs, _) -> new BotAlert(key, rs.getString("last_fingerprint"))).optional();
    }

    @Override
    public boolean resolve(BotAlert alert) {
        return jdbc.sql("""
                UPDATE telegram_bot_alert_state SET resolved_at = :now
                WHERE alert_key = :key AND last_fingerprint = :fingerprint AND resolved_at IS NULL
                """)
                .param("now", Timestamp.from(clock.instant()))
                .param("key", alert.key())
                .param("fingerprint", alert.fingerprint()).update() == 1;
    }
}
