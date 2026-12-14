package com.studentunion.telegrambot.state.jdbc;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotNavigation;

/** 短令牌不编码用户、版本或业务标识。JSON 信封将版本与处理器自定义字段隔离。 */
@Repository
class JdbcBotCallbackRepository implements BotCallbackRepository {
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Clock clock;
    private final Duration ttl;

    JdbcBotCallbackRepository(JdbcClient jdbc, JsonMapper json, Clock clock, TelegramBotProperties properties) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
        this.ttl = properties.interaction().callbackTtl();
    }

    @Override
    @Transactional
    public String issue(TelegramOperator operator, BotCallbackAction action) {
        if (action.idempotencyKey() != null && jdbc.sql("""
                INSERT INTO telegram_bot_adjustment_key (idempotency_key) VALUES (?) ON CONFLICT DO NOTHING
                """).param(action.idempotencyKey()).update() == 0) {
            throw new ConflictException("该操作已生成确认按钮");
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        Instant now = clock.instant();
        int inserted = jdbc.sql("""
                INSERT INTO telegram_bot_callback_action
                    (token_id, telegram_user_id, operator_id, action_type, payload_json, idempotency_key,
                     expires_at, created_at)
                VALUES (:token, :telegram, :operator, :action,
                        jsonb_build_object('data', CAST(:payload AS jsonb),
                                           'expectedVersion', CAST(:version AS bigint), 'navigation', :navigation),
                        :key, :expires, :now)
                ON CONFLICT (idempotency_key) DO NOTHING
                """)
                .param("token", token)
                .param("telegram", operator.telegramUserId())
                .param("operator", operator.userId())
                .param("action", action.actionType())
                .param("payload", json.writeValueAsString(action.payload()))
                .param("version", action.expectedVersion())
                .param("navigation", BotNavigation.reusable(action))
                .param("key", action.idempotencyKey())
                .param("expires", Timestamp.from(now.plus(ttl)))
                .param("now", Timestamp.from(now)).update();
        if (inserted == 0) {
            throw new ConflictException("该操作已生成确认按钮");
        }
        return PREFIX + token;
    }

    /** 同一条更新核验双重身份与有效期。仅服务端标记的导航保留可用状态，旧令牌及写入动作均只能认领一次。 */
    @Override
    public Optional<BotCallbackAction> consume(TelegramOperator operator, String tokenId) {
        return jdbc.sql("""
                UPDATE telegram_bot_callback_action SET consumed_at =
                    CASE WHEN payload_json ->> 'navigation' = 'true' THEN NULL ELSE CAST(:now AS timestamptz) END
                WHERE token_id = :token AND telegram_user_id = :telegram AND operator_id = :operator
                    AND consumed_at IS NULL AND expires_at > :now
                RETURNING action_type, payload_json -> 'data' AS payload,
                    CAST(payload_json ->> 'expectedVersion' AS bigint) AS version, idempotency_key
                """)
                .param("now", Timestamp.from(clock.instant()))
                .param("token", tokenId)
                .param("telegram", operator.telegramUserId())
                .param("operator", operator.userId())
                .query((rs, _) -> new BotCallbackAction(rs.getString("action_type"),
                        json.readTree(rs.getString("payload")), rs.getObject("version", Long.class),
                        rs.getString("idempotency_key")))
                .optional();
    }
}
