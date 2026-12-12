package com.studentunion.telegrambot.state.jdbc;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationStore;

/** 私聊步骤按 Telegram 用户互斥，读取和清理还必须匹配当前站内账号。 */
@Repository
class JdbcBotConversationStore implements BotConversationStore {
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Clock clock;
    private final Duration ttl;

    JdbcBotConversationStore(JdbcClient jdbc, JsonMapper json, Clock clock, TelegramBotProperties properties) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
        this.ttl = properties.interaction().conversationTtl();
    }

    @Override
    public void save(TelegramOperator operator, BotConversation conversation) {
        Instant now = clock.instant();
        jdbc.sql("""
                INSERT INTO telegram_bot_conversation
                    (telegram_user_id, operator_id, step_type, payload_json, expires_at, updated_at)
                VALUES (:telegram, :operator, :step, CAST(:payload AS jsonb), :expires, :now)
                ON CONFLICT (telegram_user_id) DO UPDATE SET operator_id = EXCLUDED.operator_id,
                    step_type = EXCLUDED.step_type, payload_json = EXCLUDED.payload_json,
                    expires_at = EXCLUDED.expires_at, updated_at = EXCLUDED.updated_at
                """)
                .param("telegram", operator.telegramUserId())
                .param("operator", operator.userId())
                .param("step", conversation.stepType())
                .param("payload", json.writeValueAsString(conversation.payload()))
                .param("expires", Timestamp.from(now.plus(ttl)))
                .param("now", Timestamp.from(now)).update();
    }

    @Override
    public Optional<BotConversation> findActive(TelegramOperator operator) {
        return jdbc.sql("""
                SELECT step_type, payload_json FROM telegram_bot_conversation
                WHERE telegram_user_id = :telegram AND operator_id = :operator AND expires_at > :now
                """)
                .param("telegram", operator.telegramUserId())
                .param("operator", operator.userId())
                .param("now", Timestamp.from(clock.instant()))
                .query((rs, _) -> new BotConversation(rs.getString("step_type"),
                        json.readTree(rs.getString("payload_json"))))
                .optional();
    }

    @Override
    public void clear(TelegramOperator operator) {
        jdbc.sql("DELETE FROM telegram_bot_conversation WHERE telegram_user_id = :telegram AND operator_id = :operator")
                .param("telegram", operator.telegramUserId())
                .param("operator", operator.userId()).update();
    }
}
