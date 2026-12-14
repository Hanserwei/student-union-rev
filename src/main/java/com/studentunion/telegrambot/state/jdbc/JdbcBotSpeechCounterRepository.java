package com.studentunion.telegrambot.state.jdbc;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.api.SpeechIntake;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.state.BotSpeechCounter;
import com.studentunion.telegrambot.state.BotSpeechCounterRepository;
import com.studentunion.telegrambot.state.GroupSpeechMessage;

/** 计数与确认均在行上原子更新，避免异步同步窗口中的读改写丢失。 */
@Repository
class JdbcBotSpeechCounterRepository implements BotSpeechCounterRepository {
    private final JdbcClient jdbc;
    private final Clock clock;
    private final SpeechIntake intake;
    private final String botKey;

    JdbcBotSpeechCounterRepository(JdbcClient jdbc, Clock clock, SpeechIntake intake,
            TelegramBotProperties properties) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.intake = intake;
        this.botKey = properties.polling().botKey();
    }

    @Override
    @Transactional
    public void increment(long telegramUserId, Instant sentAt) {
        intake.lockForCollection(LocalDate.ofInstant(sentAt, ZoneOffset.UTC));
        increase(telegramUserId, sentAt);
    }

    @Override
    @Transactional
    public void collect(GroupSpeechMessage message) {
        int inserted = jdbc.sql("""
                INSERT INTO telegram_bot_group_receipt (bot_key, chat_id, message_id)
                VALUES (?, ?, ?) ON CONFLICT DO NOTHING
                """).params(botKey, message.chatId(), message.messageId()).update();
        if (inserted == 1) {
            intake.lockForCollection(LocalDate.ofInstant(message.receivedAt(), ZoneOffset.UTC));
            increase(message.senderId(), message.receivedAt());
        }
    }

    private void increase(long telegramUserId, Instant sentAt) {
        // PostgreSQL 只保存微秒。先截断以免午夜前最后的纳秒被四舍五入到第二天。
        jdbc.sql("""
                INSERT INTO telegram_bot_speech_counter AS s
                    (stat_date, telegram_user_id, message_count, last_message_at)
                VALUES (:day, :telegram, 1, :sent)
                ON CONFLICT (stat_date, telegram_user_id) DO UPDATE SET
                    message_count = s.message_count + 1,
                    last_message_at = greatest(s.last_message_at, EXCLUDED.last_message_at)
                """)
                .param("day", LocalDate.ofInstant(sentAt, ZoneOffset.UTC))
                .param("telegram", telegramUserId)
                .param("sent", Timestamp.from(sentAt.truncatedTo(ChronoUnit.MICROS))).update();
    }

    @Override
    public List<BotSpeechCounter> pending(@Nullable BotSpeechCounter after, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("发言同步批量必须为正");
        }
        return jdbc.sql("""
                SELECT stat_date, telegram_user_id, message_count, last_message_at, synced_count
                FROM telegram_bot_speech_counter
                WHERE synced_count < message_count AND finalized_at IS NULL
                    AND (CAST(:day AS date) IS NULL OR (stat_date, telegram_user_id) > (:day, :telegram))
                ORDER BY stat_date, telegram_user_id LIMIT :limit
                """)
                .param("day", after == null ? null : after.statDate())
                .param("telegram", after == null ? 0L : after.telegramUserId())
                .param("limit", limit)
                .query((rs, _) -> new BotSpeechCounter(rs.getObject("stat_date", LocalDate.class),
                        rs.getLong("telegram_user_id"), rs.getInt("message_count"),
                        rs.getTimestamp("last_message_at").toInstant(), rs.getInt("synced_count")))
                .list();
    }

    @Override
    public void markSynced(BotSpeechCounter snapshot) {
        jdbc.sql("""
                UPDATE telegram_bot_speech_counter SET synced_count = :count, synced_at = :now
                WHERE stat_date = :day AND telegram_user_id = :telegram
                    AND synced_count < :count AND message_count >= :count
                """)
                .param("count", snapshot.messageCount())
                .param("now", Timestamp.from(clock.instant()))
                .param("day", snapshot.statDate())
                .param("telegram", snapshot.telegramUserId()).update();
    }

    @Override
    public List<BotSpeechCounter> settlementPage(LocalDate day, long afterUser, int limit) {
        return jdbc.sql("""
                SELECT telegram_user_id, message_count, last_message_at, synced_count
                FROM telegram_bot_speech_counter
                WHERE stat_date = ? AND telegram_user_id > ?
                    AND finalized_at IS NULL ORDER BY telegram_user_id LIMIT ?
                """).params(day, afterUser, limit)
                .query((rs, _) -> new BotSpeechCounter(day, rs.getLong("telegram_user_id"), rs.getInt("message_count"),
                        rs.getTimestamp("last_message_at").toInstant(), rs.getInt("synced_count")))
                .list();
    }

    @Override
    public void markFinalCounts(LocalDate day, Set<Long> accepted) {
        if (!accepted.isEmpty()) {
            jdbc.sql("""
                    UPDATE telegram_bot_speech_counter SET synced_count = message_count, synced_at = :now
                    WHERE stat_date = :day AND telegram_user_id IN (:accepted)
                        AND synced_count < message_count AND finalized_at IS NULL
                    """).param("now", Timestamp.from(clock.instant())).param("day", day).param("accepted", accepted)
                    .update();
        }
    }

    @Override
    public Set<LocalDate> openDays(LocalDate before) {
        return Set.copyOf(jdbc.sql("""
                SELECT DISTINCT stat_date FROM telegram_bot_speech_counter
                WHERE stat_date < ? AND finalized_at IS NULL
                """).param(before).query(LocalDate.class).list());
    }

    @Override
    public void finishDay(LocalDate day) {
        jdbc.sql("""
                UPDATE telegram_bot_speech_counter SET finalized_at = now()
                WHERE stat_date = ? AND finalized_at IS NULL
                """).param(day).update();
    }
}
