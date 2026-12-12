package com.studentunion.telegrambot.state;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.audit.AuditTarget;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.trace.RequestIdFilter;
import com.studentunion.telegrambot.security.BotSecurityContextRunner;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static com.studentunion.telegrambot.testsupport.BotTestOperators.operator;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("Telegram 私聊交互的持久化边界")
class BotInteractionPersistenceTests {
    private static final Instant NOW = Instant.parse("2026-06-15T12:00:00Z");
    private static final JsonNode PAYLOAD = JsonNodeFactory.instance.objectNode().put("city", "cd");
    private static final AuditAction TEST_ACTION = new AuditTarget("telegrambot", "TEST").action("TEST_REVIEW");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    BotCallbackStore tokens;
    @Autowired
    BotConversationStore conversations;
    @Autowired
    BotSecurityContextRunner runner;
    @Autowired
    CurrentUserResolver actors;
    @Autowired
    AdminAuditRecorder audit;
    @Autowired
    JdbcClient jdbc;
    @MockitoBean
    Clock clock;

    @BeforeEach
    void setClock() {
        when(clock.instant()).thenReturn(NOW);
    }

    @Test
    @DisplayName("越权或换绑后不能夺取按钮，本人仍可恢复动作、版本和业务键")
    void bindsActionToBothIds() {
        TelegramOperator owner = operator(101);
        var action = new BotCallbackAction("review", PAYLOAD, 7L, "review:1");
        String data = tokens.issue(owner, action);
        assertThat(data).matches("cb:[a-f0-9]{32}");
        String token = data.substring(BotCallbackStore.PREFIX.length());

        assertThat(tokens.consume(operator(102), token)).isEmpty();
        assertThat(tokens.consume(operator(101), token)).isEmpty();
        assertThat(tokens.consume(owner, token)).contains(action);
        assertThat(tokens.consume(owner, token)).isEmpty();
    }

    @Test
    @DisplayName("两个并发点击只有一次可取得动作")
    void singleClaim() throws Exception {
        TelegramOperator owner = operator(202);
        var action = new BotCallbackAction("read", PAYLOAD, null, null);
        String token = tokens.issue(owner, action).substring(BotCallbackStore.PREFIX.length());
        Callable<Optional<BotCallbackAction>> click = () -> tokens.consume(owner, token);

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Optional<BotCallbackAction>>> results = pool.invokeAll(List.of(click, click));

            assertThat(List.of(results.getFirst().get(), results.getLast().get()))
                    .containsExactlyInAnyOrder(Optional.of(action), Optional.empty());
        }
    }

    @Test
    @DisplayName("相同幂等键不能被新按钮覆盖")
    void rejectsDuplicateKey() {
        TelegramOperator owner = operator(303);
        var action = new BotCallbackAction("incentive.adjust.confirm", PAYLOAD, 3L, "tg-adjust:3");
        tokens.issue(owner, action);

        assertThatThrownBy(() -> tokens.issue(owner, action)).isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("令牌到达有效期终点不可再消费")
    void expiresCallback() {
        TelegramOperator owner = operator(404);
        String token = tokens.issue(owner, new BotCallbackAction("read", PAYLOAD, null, null))
                .substring(BotCallbackStore.PREFIX.length());

        when(clock.instant()).thenReturn(NOW.plus(15, ChronoUnit.MINUTES));

        assertThat(tokens.consume(owner, token)).isEmpty();
    }

    @Test
    @DisplayName("对话绑定站内账号，按保存时刻续期并在到期瞬间失效")
    void preservesOnlyActiveConversation() {
        TelegramOperator owner = operator(505);
        var next = new BotConversation("confirm", PAYLOAD);
        conversations.save(owner, new BotConversation("reason", PAYLOAD));
        when(clock.instant()).thenReturn(NOW.plusSeconds(300));
        var actions = new BotCommitActions();
        actions.capture(() -> {
            assertThat(conversations.findActive(owner)).isPresent();
            conversations.save(owner, next);
            return null;
        });

        when(clock.instant()).thenReturn(NOW.plusSeconds(600));
        assertThat(conversations.findActive(operator(505))).isEmpty();
        assertThat(conversations.findActive(owner)).contains(next);

        when(clock.instant()).thenReturn(NOW.plusSeconds(900));
        assertThat(conversations.findActive(owner)).isEmpty();
    }

    @Test
    @Transactional
    @DisplayName("管理审计表保存站内 UUID、完整角色和当前更新的服务端请求号")
    void recordsAuditUnderResolvedActor() {
        TelegramOperator operator = operator(606);
        runner.run(operator, () -> {
            String trace = RequestIdFilter.currentOrNew();
            audit.record(actors.resolve(), TEST_ACTION, "sample", null, null, Map.of());

            assertThat(jdbc.sql("""
                    SELECT actor_user_id FROM admin_audit_log
                    WHERE trace_id = ? AND actor_roles = ARRAY['MEMBER', 'REVIEWER']
                    """).param(trace).query(UUID.class).single()).isEqualTo(operator.userId());
        });
    }

    @Test
    @DisplayName("读取的旧步骤在取消后不能重新插入，新的同名步骤也不能被旧操作推进")
    void refusesStaleConversation() {
        TelegramOperator owner = operator(607);
        var original = new BotConversation("reason", PAYLOAD);
        var next = new BotConversation("confirm", PAYLOAD);
        conversations.save(owner, original);
        var pending = new BotCommitActions();

        pending.capture(() -> {
            assertThat(conversations.findActive(owner)).contains(original);
            return null;
        });
        conversations.clear(owner);
        assertThatThrownBy(() -> pending.capture(() -> {
            conversations.save(owner, next);
            return null;
        })).isInstanceOf(ConflictException.class);
        assertThat(conversations.findActive(owner)).isEmpty();

        conversations.save(owner, original);
        assertThatThrownBy(() -> pending.capture(() -> {
            conversations.save(owner, next);
            return null;
        })).isInstanceOf(ConflictException.class);
        assertThat(conversations.findActive(owner)).contains(original);
    }
}
