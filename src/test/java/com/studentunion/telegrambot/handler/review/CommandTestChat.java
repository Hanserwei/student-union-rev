package com.studentunion.telegrambot.handler.review;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.jspecify.annotations.Nullable;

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
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationRepository;
import com.studentunion.telegrambot.testsupport.BotCallbackStub;
import com.studentunion.telegrambot.testsupport.BotConversationStub;
import com.studentunion.telegrambot.testsupport.BotReplyRecorder;
import com.studentunion.telegrambot.testsupport.BotTestOperators;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.deliver;
import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static com.studentunion.telegrambot.testsupport.BotTestSettings.textCards;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.spy;

/** 用实际签发的按钮串起私聊步骤，断言处理器声明了对应路由，避免测试直接伪造成功路径。 */
public abstract class CommandTestChat {
    protected static final TelegramOperator REVIEWER = BotTestOperators.operator(81);
    protected static final TelegramOperator ADMIN = new TelegramOperator(REVIEWER.userId(), "admin", "管理员",
            new CurrentUser(REVIEWER.userId().toString(), Set.of(ActorRole.ADMIN)), REVIEWER.telegramUserId());
    private static final TelegramUser SENDER = new TelegramUser(REVIEWER.telegramUserId(), false, "outside");
    private static final TelegramChat CHAT = new TelegramChat(SENDER.id(), "private");

    protected final ConsoleLinkBuilder links = new ConsoleLinkBuilder(properties(
            Map.of("app.telegram-bot.console-base-url", "https://console.example.org/app")));
    private final BotReplyRecorder replies = new BotReplyRecorder(SENDER.id());
    protected final TelegramApiClient api = replies.api();
    protected final BotCallbackStub callbacks = spy(new BotCallbackStub());
    protected final BotCardPresenter presenter = textCards(api, callbacks);
    protected final BotConversationRepository conversations = spy(new BotConversationStub());
    protected TelegramOperator operator = REVIEWER;

    protected abstract BotCommandHandler handler();

    protected TelegramText command(String text) {
        String[] parts = text.substring(1).split(" ", 2);
        assertThat(handler().commands()).contains(parts[0]);
        replies.reset();
        handler().handleCommand(
                new BotCommandContext(operator, message(text), parts[0], parts.length > 1 ? parts[1] : ""));
        return response();
    }

    protected TelegramText click(String label) {
        InlineKeyboardButton button = buttons().stream().filter(item -> item.text().equals(label))
                .findFirst().orElseThrow(() -> new AssertionError("缺少按钮 " + label));
        String key = Objects.requireNonNull(button.callbackData()).substring(BotCallbackRepository.PREFIX.length());
        BotCallbackAction action = callbacks.consume(operator, key).orElseThrow();
        return click(action);
    }

    protected TelegramText click(BotCallbackAction action) {
        assertThat(handler().callbackActions()).contains(action.actionType());
        TelegramMessage original = message("旧消息");
        var query = new TelegramCallbackQuery("q", SENDER, original, "cb:opaque");
        replies.reset();
        deliver(() -> handler().handleCallback(new BotCallbackContext(operator, query, original, action)));
        return response();
    }

    protected TelegramText reply(@Nullable String text) {
        BotConversation step = conversations.findActive(operator).orElseThrow();
        assertThat(handler().conversationSteps()).contains(step.stepType());
        replies.reset();
        handler().handleConversation(new BotConversationContext(operator, message(text), step));
        return response();
    }

    protected BotCallbackAction action(String label) {
        return buttons().stream().filter(button -> label.equals(button.text()))
                .map(button -> callbacks.peek(Objects.requireNonNull(button.callbackData()))).findFirst().orElseThrow();
    }

    protected List<InlineKeyboardButton> buttons() {
        return replies.buttons();
    }

    private TelegramText response() {
        TelegramText text = replies.last();
        assertThat(text.parseMode()).isEqualTo("HTML");
        assertThat(text.text().codePointCount(0, text.text().length())).isLessThanOrEqualTo(TelegramText.LIMIT);
        return text;
    }

    private static TelegramMessage message(@Nullable String text) {
        return new TelegramMessage(1, CHAT, SENDER, 1, text);
    }
}
