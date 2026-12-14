package com.studentunion.telegrambot.handler;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.DomainException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramCallbackQuery;
import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.security.BotSecurityContextRunner;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationRepository;

import static com.studentunion.telegrambot.testsupport.BotTestOperators.operator;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.matches;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Telegram 更新路由")
class TelegramUpdateDispatcherTests {
    private static final TelegramUser USER = new TelegramUser(81, false, "outside");
    private static final TelegramChat PRIVATE = new TelegramChat(USER.id(), "private");
    private static final TelegramOperator OPERATOR = operator(USER.id());

    private final TelegramOperatorLookup lookup = mock();
    private final TelegramApiClient api = mock();
    private final BotCommandHandler handler = mock();
    private final BotGroupMessageListener listener = mock();
    private final BotConversationRepository conversations = mock();
    private final BotCallbackRepository tokens = mock();
    private final BotOperatorExecutor operators = new BotOperatorExecutor(lookup, new BotSecurityContextRunner(), api);
    private TelegramUpdateDispatcher dispatcher;

    @BeforeEach
    void registerRoutes() {
        when(handler.commands()).thenReturn(Set.of("review"));
        when(handler.callbackActions()).thenReturn(Set.of("review.confirm"));
        when(handler.conversationSteps()).thenReturn(Set.of("reason"));
        when(lookup.findActiveOperator(USER.id())).thenReturn(Optional.of(OPERATOR));
        dispatcher = create(List.of(handler));
    }

    @Nested
    @DisplayName("隔离更新来源")
    class Sources {
        @ParameterizedTest
        @ValueSource(strings = {"group", "supergroup"})
        @DisplayName("群聊管理命令既不执行也不计为发言")
        void ignoresGroupCommands(String type) {
            dispatcher.dispatch(message(new TelegramChat(-5, type), "/review@bot"));

            verifyNoInteractions(lookup, api, tokens, conversations, listener);
            verify(handler, never()).handleCommand(any());
        }

        @Test
        @DisplayName("群聊普通发言仅交给群监听器")
        void deliversGroupMessages() {
            TelegramUpdate update = message(new TelegramChat(-5, "supergroup"), "普通发言");

            dispatcher.dispatch(update);

            verify(listener).onGroupMessage(update.message());
            verifyNoInteractions(lookup, api, tokens, conversations);
        }

        @Test
        @DisplayName("群内按钮不进入管理路由")
        void ignoresGroupButtons() {
            dispatcher.dispatch(callback(new TelegramChat(-5, "group"), "cb:t"));

            verifyNoInteractions(lookup, api, tokens, conversations, listener);
        }

        @Test
        @DisplayName("未绑定或不具备操作员角色时拒绝访问对话及命令")
        void rejectsNonOperator() {
            when(lookup.findActiveOperator(USER.id())).thenReturn(Optional.empty());

            dispatcher.dispatch(message(PRIVATE, "/review"));

            verify(api).sendMessage(eq(USER.id()), contains("绑定"));
            verifyNoInteractions(tokens, conversations);
            verify(handler, never()).handleCommand(any());
        }
    }

    @Nested
    @DisplayName("私聊路由优先级")
    class PrivateInputs {
        @Test
        @DisplayName("取消优先于活跃对话，直接清理当前操作员状态")
        void cancelsFirst() {
            dispatcher.dispatch(message(PRIVATE, "/cancel"));

            verify(conversations).clear(OPERATOR);
            verify(conversations, never()).findActive(any());
            verify(handler, never()).handleConversation(any());
            verify(api).sendMessage(eq(USER.id()), contains("已取消"));
        }

        @Test
        @DisplayName("活跃步骤接收普通命令形式的输入")
        void prefersActiveStep() {
            var step = new BotConversation("reason", JsonNodeFactory.instance.objectNode());
            when(conversations.findActive(OPERATOR)).thenReturn(Optional.of(step));
            TelegramUpdate update = message(PRIVATE, "/review");

            dispatcher.dispatch(update);

            verify(handler).handleConversation(new BotConversationContext(OPERATOR, update.message(), step));
            verify(handler, never()).handleCommand(any());
        }

        @Test
        @DisplayName("命令只在实时操作员上下文中运行，并保留多词参数")
        void dispatchesAuthenticatedCommand() {
            var resolver = new CurrentUserResolver(new AuthenticationTrustResolverImpl());
            TelegramUpdate update = message(PRIVATE, "/Review@bot  123 复核 ");
            doAnswer(_ -> {
                assertThat(resolver.resolve()).isEqualTo(OPERATOR.actor());
                return null;
            }).when(handler).handleCommand(any());

            dispatcher.dispatch(update);

            verify(handler).handleCommand(new BotCommandContext(OPERATOR, update.message(), "review", "123 复核"));
            assertThat(resolver.resolve().isGuest()).isTrue();
        }

        @Test
        @DisplayName("业务冲突提示 409 和刷新建议")
        void explainsConflict() {
            doThrow(new ConflictException("记录已变更")).when(handler).handleCommand(any());

            dispatcher.dispatch(message(PRIVATE, "/review"));

            verify(api).sendMessage(eq(USER.id()), contains("409"));
            verify(api).sendMessage(eq(USER.id()), contains("刷新"));
        }

        static Stream<DomainException> failures() {
            return Stream.of(new BusinessException("输入无效"), new ForbiddenException("禁止操作"),
                    new ResourceNotFoundException("已删除"));
        }

        @ParameterizedTest
        @MethodSource("failures")
        @DisplayName("业务拒绝、无权限和资源缺失均提供中文提示")
        void respondsInChinese(DomainException failure) {
            doThrow(failure).when(handler).handleCommand(any());

            dispatcher.dispatch(message(PRIVATE, "/review"));

            verify(api).sendMessage(eq(USER.id()), matches(".*(输入无效|权限不足|未找到目标).*"));
        }
    }

    @Nested
    @DisplayName("一次性私聊按钮")
    class Callbacks {
        @Test
        @DisplayName("重新检查角色，撤权后不尝试认领按钮")
        void refusesRevokedActor() {
            when(lookup.findActiveOperator(USER.id())).thenReturn(Optional.empty());
            TelegramUpdate update = callback(PRIVATE, "cb:t");

            dispatcher.dispatch(update);

            verifyNoInteractions(tokens);
            verify(api).answerCallbackQuery(eq(update.callbackQuery()), contains("绑定"));
        }

        @Test
        @DisplayName("令牌归属不匹配或已消费时不执行动作")
        void refusesUnownedButton() {
            TelegramUpdate update = callback(PRIVATE, "cb:t");

            dispatcher.dispatch(update);

            verify(tokens).consume(OPERATOR, "t");
            verify(handler, never()).handleCallback(any());
            verify(api).answerCallbackQuery(eq(update.callbackQuery()), contains("不属于您"));
        }

        @Test
        @DisplayName("点击者取自回调而非原消息，动作及版本仅从服务端恢复")
        void dispatchesStoredAction() {
            var action = new BotCallbackAction("review.confirm", JsonNodeFactory.instance.objectNode(), 6L, "key");
            when(tokens.consume(OPERATOR, "t")).thenReturn(Optional.of(action));
            TelegramUpdate update = callback(PRIVATE, "cb:t");

            dispatcher.dispatch(update);

            TelegramCallbackQuery query = update.callbackQuery();
            verify(handler).handleCallback(new BotCallbackContext(OPERATOR, query, query.message(), action));
            verify(api).answerCallbackQuery(query, null);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"command", "action", "step", "cancel"})
    @DisplayName("命令归一化后重名、动作或步骤重复、占用取消命令均阻止启动")
    void rejectsDuplicateRoutes(String type) {
        BotCommandHandler other = mock();
        switch (type) {
            case "command" -> when(other.commands()).thenReturn(Set.of("/REVIEW"));
            case "action" -> when(other.callbackActions()).thenReturn(Set.of("review.confirm"));
            case "step" -> when(other.conversationSteps()).thenReturn(Set.of("reason"));
            case "cancel" -> when(other.commands()).thenReturn(Set.of("cancel"));
        }

        assertThatThrownBy(() -> create(List.of(handler, other))).isInstanceOf(IllegalStateException.class);
    }

    private TelegramUpdateDispatcher create(List<BotCommandHandler> handlers) {
        return new TelegramUpdateDispatcher(handlers, List.of(listener), operators, conversations, tokens,
                (_, _, action) -> action.get());
    }

    private static TelegramUpdate message(TelegramChat chat, String text) {
        return new TelegramUpdate(1, new TelegramMessage(12, chat, USER, 100, text), null);
    }

    private static TelegramUpdate callback(TelegramChat chat, String data) {
        var bot = new TelegramUser(99, true, "bot");
        var original = new TelegramMessage(12, chat, bot, 100, "确认");
        return new TelegramUpdate(2, null, new TelegramCallbackQuery("q", USER, original, data));
    }
}
