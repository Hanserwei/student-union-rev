package com.studentunion.telegrambot.handler.review;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramCallbackQuery;
import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationRepository;
import com.studentunion.telegrambot.testsupport.BotTestOperators;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 用实际签发的按钮串起私聊步骤，断言处理器声明了对应路由，避免测试直接伪造成功路径。 */
public abstract class CommandTestChat {
    protected static final TelegramOperator REVIEWER = BotTestOperators.operator(81);
    protected static final TelegramOperator ADMIN = new TelegramOperator(REVIEWER.userId(), "admin", "管理员",
            new CurrentUser(REVIEWER.userId().toString(), Set.of(ActorRole.ADMIN)), REVIEWER.telegramUserId());
    private static final TelegramUser SENDER = new TelegramUser(REVIEWER.telegramUserId(), false, "outside");
    private static final TelegramChat CHAT = new TelegramChat(SENDER.id(), "private");

    protected final ConsoleLinkBuilder links = new ConsoleLinkBuilder(properties(
            Map.of("app.telegram-bot.console-base-url", "https://console.example.org/app")));
    protected final TelegramApiClient api = mock();
    protected final BotCallbackRepository callbacks = mock();
    protected final BotConversationRepository conversations = mock();
    protected TelegramOperator operator = REVIEWER;

    private final Map<String, BotCallbackAction> issued = new HashMap<>();
    private @Nullable BotConversation active;
    private @Nullable TelegramText response;

    @BeforeEach
    void prepareChat() {
        when(callbacks.issue(any(), any())).thenAnswer(call -> {
            assertThat((TelegramOperator) call.getArgument(0)).isEqualTo(operator);
            String token = "cb:" + UUID.randomUUID().toString().replace("-", "");
            issued.put(token, call.getArgument(1));
            return token;
        });
        when(conversations.findActive(any())).thenAnswer(_ -> Optional.ofNullable(active));
        doAnswer(call -> {
            active = call.getArgument(1);
            return null;
        }).when(conversations).save(any(), any());
        doAnswer(_ -> active = null).when(conversations).clear(any());
        when(api.sendMessage(eq(CHAT.id()), any(TelegramText.class))).thenAnswer(call -> capture(call.getArgument(1)));
        when(api.editMessageText(any(), any())).thenAnswer(call -> capture(call.getArgument(1)));
    }

    protected abstract BotCommandHandler handler();

    protected TelegramText command(String text) {
        String[] parts = text.substring(1).split(" ", 2);
        assertThat(handler().commands()).contains(parts[0]);
        response = null;
        handler().handleCommand(
                new BotCommandContext(operator, message(text), parts[0], parts.length > 1 ? parts[1] : ""));
        return Objects.requireNonNull(response);
    }

    protected TelegramText click(String label) {
        InlineKeyboardButton button = buttons().stream().filter(item -> item.text().equals(label))
                .findFirst().orElseThrow(() -> new AssertionError("缺少按钮 " + label));
        BotCallbackAction action = Objects.requireNonNull(issued.remove(button.callbackData()));
        return click(action);
    }

    protected TelegramText click(BotCallbackAction action) {
        assertThat(handler().callbackActions()).contains(action.actionType());
        TelegramMessage original = message("旧消息");
        var query = new TelegramCallbackQuery("q", SENDER, original, "cb:opaque");
        response = null;
        handler().handleCallback(new BotCallbackContext(operator, query, original, action));
        return Objects.requireNonNull(response);
    }

    protected TelegramText reply(@Nullable String text) {
        BotConversation step = conversations.findActive(operator).orElseThrow();
        assertThat(handler().conversationSteps()).contains(step.stepType());
        response = null;
        handler().handleConversation(new BotConversationContext(operator, message(text), step));
        return Objects.requireNonNull(response);
    }

    protected BotCallbackAction action(String label) {
        return buttons().stream().filter(button -> label.equals(button.text()))
                .map(button -> issued.get(button.callbackData())).findFirst().orElseThrow();
    }

    protected List<InlineKeyboardButton> buttons() {
        return Objects.requireNonNull(Objects.requireNonNull(response).replyMarkup()).inlineKeyboard()
                .stream().flatMap(List::stream).toList();
    }

    private TelegramMessage capture(TelegramText text) {
        assertThat(text.parseMode()).isEqualTo("HTML");
        assertThat(text.text()).hasSizeLessThanOrEqualTo(4096);
        response = text;
        return message(text.text());
    }

    private static TelegramMessage message(@Nullable String text) {
        return new TelegramMessage(1, CHAT, SENDER, 1, text);
    }
}
