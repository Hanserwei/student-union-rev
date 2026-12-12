package com.studentunion.telegrambot.testsupport;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.annotation.ClassPathBeanDefinitionScanner;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.telegrambot.banner.BannerCardRenderer;
import com.studentunion.telegrambot.banner.BannerFontLoader;
import com.studentunion.telegrambot.banner.BannerProperties;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramApiException;
import com.studentunion.telegrambot.client.TelegramCallbackQuery;
import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramPhoto;
import com.studentunion.telegrambot.client.TelegramPhotoSize;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.TelegramUpdateDispatcher;
import com.studentunion.telegrambot.security.BotSecurityContextRunner;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackStore;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationStore;
import com.studentunion.telegrambot.state.BotInteraction;
import com.studentunion.telegrambot.state.BotNavigation;

import static com.studentunion.telegrambot.testsupport.BotTestOperators.operator;
import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 可扫描单个功能包或完整处理器的单用户对话。只替换网络、持久化和业务端口，保留实际路由、鉴权上下文和错误提示。 */
public final class AdminCommandChat {
    /** 固定在 UTC 日期边界，便于精确验证到期与停滞条件。 */
    public static final Instant NOW = Instant.parse("2026-01-02T00:00:00Z");

    private static final TelegramUser USER = new TelegramUser(81, false, null);
    private static final TelegramChat PRIVATE = new TelegramChat(USER.id(), "private");

    private final TelegramOperator reviewer = operator(USER.id());
    private final TelegramOperatorLookup lookup = mock();
    private final TelegramApiClient api = mock(CALLS_REAL_METHODS);
    private final BotConversationStore conversations = mock();
    private final BotCallbackStore callbacks = mock();
    private final Map<String, BotCallbackAction> actions = new HashMap<>();
    private final TelegramUpdateDispatcher dispatcher;
    private final List<BotCommandHandler> handlers;

    private TelegramOperator current = new TelegramOperator(reviewer.userId(), reviewer.username(),
            reviewer.displayName(),
            new CurrentUser(reviewer.userId().toString(), Set.of(ActorRole.MEMBER, ActorRole.ADMIN)),
            USER.id());
    private @Nullable BotConversation active;
    private @Nullable TelegramText response;
    private long sequence;
    private boolean photo;
    private String method = "";

    /** 使用独立的 Bean 工厂扫描真实组件。传入空类型时装配全部处理器和群监听器。 */
    public AdminCommandChat(@Nullable Class<? extends BotCommandHandler> handler, Object... ports) {
        when(lookup.findActiveOperator(USER.id())).thenAnswer(_ -> Optional.of(current));
        stubState();
        stubReplies();

        var beans = new DefaultListableBeanFactory();
        var settings = new BannerProperties(handler == null, null);
        beans.registerSingleton("bannerProperties", settings);
        beans.registerSingleton("renderer",
                new BannerCardRenderer(new BannerFontLoader(settings), Clock.fixed(NOW, ZoneOffset.UTC)));
        beans.registerSingleton("operators", lookup);
        beans.registerSingleton("interaction", (BotInteraction) (_, _, action) -> action.get());
        beans.registerSingleton("security", new BotSecurityContextRunner());
        beans.registerSingleton("telegram", api);
        beans.registerSingleton("conversations", conversations);
        beans.registerSingleton("callbacks", callbacks);
        beans.registerSingleton("clock", Clock.fixed(NOW, ZoneOffset.UTC));
        beans.registerSingleton("settings", properties(Map.of(
                "app.telegram-bot.console-base-url", "https://console.example.org",
                "app.telegram-bot.enabled", "true", "app.telegram-bot.bot-token", "test",
                "app.telegram-bot.speech.enabled", "true",
                "app.telegram-bot.speech.group-ids", "-333")));
        for (Object port : ports) {
            beans.registerSingleton(port.getClass().getName(), port);
        }
        var scanner = new ClassPathBeanDefinitionScanner(beans);

        scanner.setIncludeAnnotationConfig(false);
        scanner.getBeanDefinitionDefaults().setAutowireMode(AutowireCapableBeanFactory.AUTOWIRE_CONSTRUCTOR);
        if (handler == null) {
            scanner.scan(BotCommandHandler.class.getPackageName(), "com.studentunion.telegrambot.speech");
        } else {
            scanner.setResourcePattern("*.class");
            scanner.scan(BotCommandHandler.class.getPackageName(), handler.getPackageName());
        }
        handlers = List.copyOf(beans.getBeansOfType(BotCommandHandler.class).values());
        dispatcher = beans.getBean(TelegramUpdateDispatcher.class);
    }

    /** 返回最近一次实际调用的 Bot API 消息方法。 */
    public String method() {
        return method;
    }

    /** 返回最近一次发送的键盘，保留分组布局。 */
    public List<List<InlineKeyboardButton>> rows() {
        return Objects.requireNonNull(Objects.requireNonNull(response).replyMarkup()).inlineKeyboard();
    }

    /** 模拟同一绑定账号刚失去 ADMIN，保留 REVIEWER 使更新仍能到达处理器。 */
    public void revokeAdmin() {
        current = reviewer;
    }

    /** 模拟按钮和一次性认领令牌的有效期短于输入对话。 */
    public void expireTokens() {
        actions.clear();
    }

    /** 仅让下一条纯文本提示发送失败，回调提示仍由真实的分发器处理。 */
    public void failNextPrompt() {
        doThrow(mock(TelegramApiException.class)).when(api).editMessageText(any(), any());
    }

    /** 发送私聊指令或步骤输入，空值模拟非文本消息。 */
    public String send(@Nullable String text) {
        var message = new TelegramMessage(++sequence, PRIVATE, USER, NOW.getEpochSecond(), text);
        return dispatch(new TelegramUpdate(sequence, message, null));
    }

    /** 按显示文案点击上一张卡片上的实际令牌，返回回复正文或分发器给出的回调提示。 */
    public String click(String label) {
        String token = buttons().stream().filter(button -> button.text().equals(label))
                .findFirst().orElseThrow(() -> new AssertionError("找不到按钮 " + label)).callbackData();
        return clickToken(Objects.requireNonNull(token));
    }

    /** 可重放同一个真实按钮，核对一次性认领和权限变化。 */
    public String clickToken(String token) {
        var original = new TelegramMessage(sequence, PRIVATE, null, NOW.getEpochSecond(), null,
                photo ? List.of(new TelegramPhotoSize(1200, 460)) : null);
        var query = new TelegramCallbackQuery("query", USER, original, token);
        return dispatch(new TelegramUpdate(++sequence, null, query));
    }

    /** 在允许计数的群内分发更新。群聊不得触发操作员查询、回复或消费按钮。 */
    public void groupMessage(String text) {
        var group = new TelegramChat(-333, "supergroup");
        var message = new TelegramMessage(++sequence, group, USER, NOW.getEpochSecond(), text);
        dispatcher.dispatch(new TelegramUpdate(sequence, message, null));
        org.mockito.Mockito.verifyNoInteractions(lookup, api, callbacks, conversations);
    }

    /** 返回完整注册表的来源，供测试比对帮助文本、按钮与实际登记的步骤。 */
    public List<BotCommandHandler> handlers() {
        return handlers;
    }

    /** 按令牌检查签发时的服务端快照，不能从客户端标识本身解析业务字段。 */
    public BotCallbackAction issued(String token) {
        return Objects.requireNonNull(actions.get(token.substring(BotCallbackStore.PREFIX.length())));
    }

    /** 返回当前站内主体，供端口审计参数核对。 */
    public CurrentUser actor() {
        return current.actor();
    }

    /** 读取上一条回复的全部按钮，纯文本回复返回空集合。 */
    public List<InlineKeyboardButton> buttons() {
        TelegramText reply = Objects.requireNonNull(response);
        return reply.replyMarkup() == null
                ? List.of()
                : reply.replyMarkup().inlineKeyboard().stream().flatMap(List::stream).toList();
    }

    private String dispatch(TelegramUpdate update) {
        response = null;
        dispatcher.dispatch(update);
        return Objects.requireNonNull(response, "本轮没有收到私聊回复").text();
    }

    /** 内存令牌一次消费，对话显式清理后才恢复普通命令路由。 */
    private void stubState() {
        when(callbacks.issue(any(), any())).thenAnswer(call -> {
            String token = Long.toString(++sequence);
            actions.put(token, call.getArgument(1));
            return BotCallbackStore.PREFIX + token;
        });
        when(callbacks.consume(any(), anyString()))
                .thenAnswer(call -> {
                    String key = call.getArgument(1);
                    BotCallbackAction action = actions.get(key);
                    if (action != null && !BotNavigation.reusable(action)) {
                        actions.remove(key);
                    }
                    return Optional.ofNullable(action);
                });
        when(conversations.findActive(any())).thenAnswer(_ -> Optional.ofNullable(active));
        doAnswer(call -> active = call.getArgument(1)).when(conversations).save(any(), any());
        doAnswer(_ -> active = null).when(conversations).clear(any());
    }

    private void stubReplies() {
        when(api.sendPhoto(eq(USER.id()), any())).thenAnswer(call -> capturePhoto("sendPhoto", call.getArgument(1)));
        when(api.editMessageMedia(any(), any()))
                .thenAnswer(call -> capturePhoto("editMessageMedia", call.getArgument(1)));
        when(api.editMessageCaption(any(), any())).thenAnswer(call -> {
            method = "editMessageCaption";
            response = call.getArgument(1);
            return null;
        });
        when(api.sendMessage(eq(USER.id()), any(TelegramText.class))).thenAnswer(call -> {
            photo = false;
            method = "sendMessage";
            response = call.getArgument(1);
            return null;
        });
        when(api.editMessageText(any(), any())).thenAnswer(call -> {
            method = "editMessageText";
            response = call.getArgument(1);
            return null;
        });
        doAnswer(call -> {
            response = new TelegramText(call.getArgument(1), null, null);
            return null;
        }).when(api).answerCallbackQuery(any(), notNull());
    }

    private @Nullable TelegramMessage capturePhoto(String operation, TelegramPhoto content) {
        method = operation;
        photo = true;
        response = new TelegramText(content.caption(), content.parseMode(), content.replyMarkup());
        return null;
    }
}
