package com.studentunion.telegrambot.handler.identity;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.mockito.ArgumentCaptor;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.identity.api.IdentityUserBrief;
import com.studentunion.identity.api.IdentityUserSnapshot;
import com.studentunion.incentive.api.IncentiveOpsPort;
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
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationRepository;
import com.studentunion.telegrambot.testsupport.BotConversationStub;

import static com.studentunion.telegrambot.testsupport.BotTestOperators.operator;
import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static com.studentunion.telegrambot.testsupport.BotTestSettings.textCards;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 两组指令共用的私聊样本。通过实际签发的令牌选取按钮，避免测试自行构造成功路径的业务快照。 */
public abstract class MemberCommandFixture {
    protected static final UUID MEMBER = UUID.randomUUID();
    protected static final TelegramOperator ADMIN = admin(UUID.randomUUID());
    protected static final TelegramOperator REVIEWER = operator(91);
    protected static final TelegramUser SENDER = new TelegramUser(ADMIN.telegramUserId(), false, "operator");
    protected static final String CONSOLE = "https://console.example.org/manage";

    protected final IdentityOpsPort identity = mock();
    protected final IncentiveOpsPort incentives = mock();
    protected final TelegramApiClient api = mock();
    protected final BotConversationRepository conversations = spy(new BotConversationStub());
    protected final BotCallbackRepository callbacks = mock();
    protected final MemberAdminChat chat = new MemberAdminChat(textCards(api, callbacks), conversations);
    protected final ConsoleLinkBuilder links = new ConsoleLinkBuilder(properties(
            Map.of("app.telegram-bot.console-base-url", CONSOLE)));

    private final Map<String, BotCallbackAction> issued = new HashMap<>();

    private @Nullable TelegramText latest;

    protected MemberCommandFixture() {
        when(api.sendMessage(eq(SENDER.id()), any(TelegramText.class))).thenAnswer(call -> {
            latest = call.getArgument(1);
            return message(21, null);
        });
        when(api.editMessageText(any(), any())).thenAnswer(call -> {
            latest = call.getArgument(1);
            return call.getArgument(0);
        });
        when(callbacks.issue(eq(ADMIN), any())).thenAnswer(invocation -> {
            String token = BotCallbackRepository.PREFIX + issued.size();
            issued.put(token, invocation.getArgument(1));
            return token;
        });
    }

    protected static TelegramOperator admin(UUID id) {
        var actor = new CurrentUser(id.toString(), Set.of(ActorRole.ADMIN, ActorRole.MEMBER));
        return new TelegramOperator(id, "admin", "管理员", actor, 5_000_000_001L);
    }

    protected static IdentityUserSnapshot member(UUID id, String status) {
        return new IdentityUserSnapshot(id, "autumn", "小秋", status,
                Set.of(ActorRole.MEMBER, ActorRole.REVIEWER), Set.of("cq", "cd"),
                true, Instant.EPOCH, 2, 1, 0, 7);
    }

    protected static IdentityUserBrief brief(UUID id, String username) {
        return new IdentityUserBrief(id, username, "小秋", "ACTIVE", Set.of(ActorRole.MEMBER), true, 7);
    }

    protected static TelegramMessage message(long id, @Nullable String text) {
        return new TelegramMessage(id, new TelegramChat(SENDER.id(), "private"), SENDER, 100, text);
    }

    protected static BotCommandContext command(String command, String arguments) {
        return new BotCommandContext(ADMIN, message(20, "/" + command + " " + arguments), command, arguments);
    }

    protected static BotCallbackContext click(BotCallbackAction action) {
        TelegramMessage card = message(21, "按钮原文不参与业务参数解析");
        var query = new TelegramCallbackQuery("query", SENDER, card, "cb:opaque");
        return new BotCallbackContext(ADMIN, query, card, action);
    }

    protected BotConversationContext reply(@Nullable String reason) {
        ArgumentCaptor<BotConversation> step = ArgumentCaptor.forClass(BotConversation.class);
        verify(conversations, atLeastOnce()).save(eq(ADMIN), step.capture());
        return new BotConversationContext(ADMIN, message(22, reason), step.getValue());
    }

    protected TelegramText card() {
        return Objects.requireNonNull(latest);
    }

    protected List<InlineKeyboardButton> buttons() {
        return Objects.requireNonNull(card().replyMarkup()).inlineKeyboard().stream().flatMap(List::stream).toList();
    }

    protected BotCallbackAction action(String label) {
        InlineKeyboardButton button = buttons().stream().filter(item -> label.equals(item.text()))
                .findFirst().orElseThrow();
        return Objects.requireNonNull(issued.get(button.callbackData()));
    }
}
