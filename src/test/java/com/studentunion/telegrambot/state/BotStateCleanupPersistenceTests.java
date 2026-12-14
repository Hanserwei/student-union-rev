package com.studentunion.telegrambot.state;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.error.ConflictException;

import static com.studentunion.telegrambot.testsupport.BotTestOperators.operator;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@DisplayName("短期载荷清理与待核对任务保留")
class BotStateCleanupPersistenceTests extends BotStatePersistenceFixture {
    @Autowired
    BotCallbackRepository callbacks;
    @Autowired
    ApplicationContext context;

    @Test
    @DisplayName("清理移除过期卡片但保留业务去重键及仍有效的按钮")
    void purgesExpiredPayloads() {
        TelegramOperator owner = operator(701);
        var action = new BotCallbackAction("incentive.adjust.confirm",
                JsonNodeFactory.instance.objectNode().put("amount", 10), null, "tg-adjust:retention");
        when(clock.instant()).thenReturn(Instant.now().minusSeconds(3600));
        String old = callbacks.issue(owner, action).substring(BotCallbackRepository.PREFIX.length());
        when(clock.instant()).thenReturn(Instant.now());
        var active = new BotCallbackAction("menu", JsonNodeFactory.instance.objectNode(), null, null);
        String current = callbacks.issue(owner, active).substring(BotCallbackRepository.PREFIX.length());

        ReflectionTestUtils.invokeMethod(context.getBean("botStateCleanup"), "sweep");

        assertThat(jdbc.sql("SELECT count(*) FROM telegram_bot_callback_action WHERE token_id = ?")
                .param(old).query(Integer.class).single()).isZero();
        assertThat(callbacks.consume(owner, current)).contains(active);
        assertThatThrownBy(() -> callbacks.issue(owner, action)).isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("超过五分钟的在途任务转人工核对，近期在途任务不受影响")
    void isolatesAbandonedDeliveries() {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO telegram_bot_notified_event (event_type, event_id) VALUES ('sample', ?)")
                .param(id).update();
        jdbc.sql("""
                INSERT INTO telegram_bot_delivery (id, bot_key, event_type, event_id, chat_id, card,
                    due_at, status, updated_at)
                SELECT gen_random_uuid(), 'default', 'sample', ?, age, '{}', now(), 'SENDING',
                    now() - age * interval '1 minute' FROM (VALUES (4), (6)) AS samples(age)
                """).param(id).update();

        ReflectionTestUtils.invokeMethod(context.getBean("botStateCleanup"), "sweep");

        assertThat(jdbc.sql("SELECT status FROM telegram_bot_delivery WHERE event_id = ? ORDER BY chat_id")
                .param(id).query(String.class).list()).containsExactly("SENDING", "REVIEW");
    }
}
