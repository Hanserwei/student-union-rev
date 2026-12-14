package com.studentunion.telegrambot.state.jdbc;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.state.BotCommitActions;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationRepository;

/** 私聊步骤按 Telegram 用户互斥，读取和清理还必须匹配当前站内账号。 */
@Repository
class JdbcBotConversationRepository implements BotConversationRepository {
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Clock clock;
    private final Duration ttl;

    JdbcBotConversationRepository(JdbcClient jdbc, JsonMapper json, Clock clock, TelegramBotProperties properties) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
        this.ttl = properties.interaction().conversationTtl();
    }

    @Override
    public void save(TelegramOperator operator, BotConversation conversation) {
        Instant now = clock.instant();
        UUID step = UUID.randomUUID();
        UUID expected = BotCommitActions.expectedStep();
        // 只有开启步骤才允许 INSERT。推进旧步骤在取消、换绑、到期时都必须失败。
        String sql = expected == null ? """
                INSERT INTO telegram_bot_conversation AS c
                    (telegram_user_id, operator_id, step_type, payload_json, expires_at, updated_at, step_id)
                VALUES (:telegram, :operator, :step, CAST(:payload AS jsonb), :expires, :now, :stepId)
                ON CONFLICT (telegram_user_id) DO UPDATE SET
                    operator_id = EXCLUDED.operator_id, step_id = EXCLUDED.step_id,
                    step_type = EXCLUDED.step_type, payload_json = EXCLUDED.payload_json,
                    expires_at = EXCLUDED.expires_at, updated_at = EXCLUDED.updated_at
                WHERE c.operator_id <> EXCLUDED.operator_id OR c.expires_at <= :now
                """ : """
                UPDATE telegram_bot_conversation
                SET step_type = :step, payload_json = CAST(:payload AS jsonb), step_id = :stepId,
                    expires_at = :expires, updated_at = :now
                WHERE telegram_user_id = :telegram AND operator_id = :operator
                    AND step_id = :expected AND expires_at > :now
                """;
        int changed = jdbc.sql(sql)
                .param("telegram", operator.telegramUserId())
                .param("operator", operator.userId())
                .param("step", conversation.stepType())
                .param("payload", json.writeValueAsString(conversation.payload()))
                .param("expires", Timestamp.from(now.plus(ttl)))
                .param("expected", BotCommitActions.expectedStep()).param("stepId", step)
                .param("now", Timestamp.from(now)).update();
        if (changed == 0) {
            throw new ConflictException("已有其他输入步骤，请重新核对当前对话");
        }
        BotCommitActions.observe(step);
        // 发送提示时其他请求可以取消或开启新步骤，补偿只能删除本次实际写入的那一版。
        BotCommitActions.onFailure(() -> jdbc.sql("""
                DELETE FROM telegram_bot_conversation WHERE telegram_user_id = ? AND operator_id = ? AND step_id = ?
                """).params(operator.telegramUserId(), operator.userId(), step).update());
    }

    @Override
    public Optional<BotConversation> findActive(TelegramOperator operator) {
        return jdbc.sql("""
                SELECT step_type, payload_json, step_id FROM telegram_bot_conversation
                WHERE telegram_user_id = :telegram AND operator_id = :operator AND expires_at > :now FOR UPDATE
                """)
                .param("telegram", operator.telegramUserId())
                .param("operator", operator.userId())
                .param("now", Timestamp.from(clock.instant()))
                .query((rs, _) -> {
                    BotCommitActions.observe(rs.getObject("step_id", UUID.class));
                    return new BotConversation(rs.getString("step_type"), json.readTree(rs.getString("payload_json")));
                })
                .optional();
    }

    @Override
    public void clear(TelegramOperator operator) {
        UUID expected = BotCommitActions.expectedStep();
        Optional<UUID> deleted = jdbc.sql("""
                DELETE FROM telegram_bot_conversation WHERE telegram_user_id = :telegram AND operator_id = :operator
                    AND (CAST(:expected AS uuid) IS NULL OR (step_id = :expected AND expires_at > :now))
                RETURNING step_id
                """).param("telegram", operator.telegramUserId()).param("operator", operator.userId())
                .param("expected", expected).param("now", Timestamp.from(clock.instant()))
                .query(UUID.class).optional();
        if (expected != null && deleted.isEmpty()) {
            throw new ConflictException("对话已过期或已经变更");
        }
        deleted.ifPresent(BotCommitActions::removed);
    }
}
