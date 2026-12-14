package com.studentunion.telegrambot.state.jdbc;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.telegrambot.state.BotPollingCursorRepository;

/** 单个 Bot 由一个接收者顺序处理，重复确认不回退断点。 */
@Repository
class JdbcBotPollingCursorRepository implements BotPollingCursorRepository {
    // Telegram 连续一周无更新后可能重选序号，提前一天切回最早未确认位置，避免跨界请求带旧高位。
    private static final Duration RESET_AFTER = Duration.ofDays(6);
    private final JdbcClient jdbc;
    private final Clock clock;

    JdbcBotPollingCursorRepository(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public long nextOffset(String botKey) {
        return jdbc.sql(
                "SELECT last_update_id FROM telegram_bot_polling_cursor WHERE bot_key = :key AND updated_at > :cutoff")
                .param("cutoff", Timestamp.from(clock.instant().minus(RESET_AFTER)))
                .param("key", botKey).query(Long.class).optional().map(Math::incrementExact).orElse(0L);
    }

    @Override
    public void advance(String botKey, long updateId) {
        jdbc.sql("""
                INSERT INTO telegram_bot_polling_cursor AS c (bot_key, last_update_id, updated_at)
                VALUES (:key, :id, :now)
                ON CONFLICT (bot_key) DO UPDATE SET last_update_id = EXCLUDED.last_update_id,
                    updated_at = EXCLUDED.updated_at
                WHERE c.last_update_id < EXCLUDED.last_update_id OR c.updated_at <= :cutoff
                """)
                .param("key", botKey)
                .param("id", updateId)
                .param("cutoff", Timestamp.from(clock.instant().minus(RESET_AFTER)))
                .param("now", Timestamp.from(clock.instant())).update();
    }
}
