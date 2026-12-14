package com.studentunion.telegrambot.state;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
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
import com.studentunion.telegrambot.testsupport.BotCallbackStub;

import static com.studentunion.telegrambot.testsupport.BotTestOperators.operator;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@DisplayName("Telegram 私聊交互的持久化边界")
class BotInteractionPersistenceTests extends BotStatePersistenceFixture {
    private static final JsonNode PAYLOAD = JsonNodeFactory.instance.objectNode().put("city", "cd");
    private static final AuditAction TEST_ACTION = new AuditTarget("telegrambot", "TEST").action("TEST_REVIEW");

    @Autowired
    BotCallbackRepository tokens;
    @Autowired
    BotConversationRepository conversations;
    @Autowired
    BotSecurityContextRunner runner;
    @Autowired
    CurrentUserResolver actors;
    @Autowired
    AdminAuditRecorder audit;
    @Test
    @DisplayName("越权或换绑后不能夺取按钮，本人仍可恢复动作、版本和业务键")
    void bindsActionToBothIds() {
        TelegramOperator owner = operator(101);
        var action = new BotCallbackAction("review", PAYLOAD, 7L, "review:1");
        String data = tokens.issue(owner, action);
        assertThat(data).matches("cb:[a-f0-9]{32}");
        String token = data.substring(BotCallbackRepository.PREFIX.length());

        assertThat(tokens.consume(operator(102), token)).isEmpty();
        assertThat(tokens.consume(operator(101), token)).isEmpty();
        assertThat(tokens.consume(owner, token)).contains(action);
        assertThat(tokens.consume(owner, token)).isEmpty();
    }

    @Test
    @DisplayName("内存替身与真实仓储按同一规则拒绝换绑重放，允许重复导航并仅消费一次写入")
    void sharesReplayRules() {
        TelegramOperator owner = operator(125);
        TelegramOperator rebound = operator(125);
        BotCallbackAction read = BotNavigation.to(BotNavigation.REPORT_PIN, PAYLOAD);
        var write = new BotCallbackAction("content.report_pin", PAYLOAD, 1L, null);
        for (BotCallbackRepository repository : List.of(tokens, new BotCallbackStub())) {
            String navigation = repository.issue(owner, read).substring(BotCallbackRepository.PREFIX.length());
            String change = repository.issue(owner, write).substring(BotCallbackRepository.PREFIX.length());

            assertThat(repository.consume(rebound, change)).isEmpty();
            assertThat(repository.consume(owner, navigation)).contains(read);
            assertThat(repository.consume(owner, navigation)).contains(read);
            assertThat(repository.consume(owner, change)).contains(write);
            assertThat(repository.consume(owner, change)).isEmpty();
        }
    }

    @Test
    @DisplayName("两个并发点击只有一次可取得动作")
    void singleClaim() throws Exception {
        TelegramOperator owner = operator(202);
        var action = new BotCallbackAction("read", PAYLOAD, null, null);
        String token = tokens.issue(owner, action).substring(BotCallbackRepository.PREFIX.length());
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
                .substring(BotCallbackRepository.PREFIX.length());

        when(clock.instant()).thenReturn(MIDNIGHT.plus(15, ChronoUnit.MINUTES));

        assertThat(tokens.consume(owner, token)).isEmpty();
    }

    @Test
    @DisplayName("对话绑定站内账号，按保存时刻续期并在到期瞬间失效")
    void preservesOnlyActiveConversation() {
        TelegramOperator owner = operator(505);
        var next = new BotConversation("confirm", PAYLOAD);
        conversations.save(owner, new BotConversation("reason", PAYLOAD));
        when(clock.instant()).thenReturn(MIDNIGHT.plusSeconds(300));
        var actions = new BotCommitActions();
        actions.capture(() -> {
            assertThat(conversations.findActive(owner)).isPresent();
            conversations.save(owner, next);
            return null;
        });

        when(clock.instant()).thenReturn(MIDNIGHT.plusSeconds(600));
        assertThat(conversations.findActive(operator(505))).isEmpty();
        assertThat(conversations.findActive(owner)).contains(next);

        when(clock.instant()).thenReturn(MIDNIGHT.plusSeconds(900));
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

    @Test
    @DisplayName("导航令牌在有效期内可重读，换绑、改用他人身份或过期均不能使用")
    void reusesNavigation() {
        TelegramOperator owner = operator(52);
        BotCallbackAction navigation = BotNavigation.to(BotNavigation.HOME);
        String key = tokens.issue(owner, navigation).substring(BotCallbackRepository.PREFIX.length());

        assertThat(tokens.consume(owner, key)).contains(navigation);
        assertThat(tokens.consume(operator(52), key)).isEmpty();
        assertThat(tokens.consume(operator(53), key)).isEmpty();
        assertThat(tokens.consume(owner, key)).contains(navigation);
        when(clock.instant()).thenReturn(MIDNIGHT.plusSeconds(900));
        assertThat(tokens.consume(owner, key)).isEmpty();
    }

    @Test
    @DisplayName("同一调账业务键并发签发仅一方成功，消费后仍不能重复签发")
    void claimsAdjustmentKey() throws Exception {
        TelegramOperator owner = operator(51);
        var action = new BotCallbackAction("incentive.adjust.confirm",
                JsonNodeFactory.instance.objectNode().put("amount", 10), null, "tg-adjust:test");
        Callable<Optional<String>> issue = () -> {
            try {
                return Optional.of(tokens.issue(owner, action));
            } catch (ConflictException duplicate) {
                return Optional.empty();
            }
        };

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Optional<String>>> attempts = pool.invokeAll(List.of(issue, issue));
            List<String> issued = Stream.of(attempts.getFirst().get(), attempts.getLast().get())
                    .flatMap(Optional::stream).toList();

            assertThat(issued).hasSize(1);
            String token = issued.getFirst().substring(BotCallbackRepository.PREFIX.length());
            assertThat(tokens.consume(owner, token)).contains(action);
            assertThat(tokens.consume(owner, token)).isEmpty();
            assertThat(issue.call()).isEmpty();
        }
    }

    @Test
    @DisplayName("同一 Telegram 用户重新绑定后，旧操作者不能读取或清除新账号的步骤")
    void isolatesReboundConversations() {
        TelegramOperator original = operator(52);
        TelegramOperator rebound = operator(52);
        var reason = new BotConversation("ops.reason", JsonNodeFactory.instance.objectNode().put("token", "one"));
        var next = new BotConversation("auction.reason",
                JsonNodeFactory.instance.objectNode().put("expectedVersion", 7));
        conversations.save(original, reason);
        conversations.save(rebound, next);

        conversations.clear(original);

        assertThat(conversations.findActive(original)).isEmpty();
        assertThat(conversations.findActive(rebound)).contains(next);
        conversations.clear(rebound);
        assertThat(conversations.findActive(rebound)).isEmpty();
    }
}
