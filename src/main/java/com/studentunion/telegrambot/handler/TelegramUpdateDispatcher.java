package com.studentunion.telegrambot.handler;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.client.TelegramCallbackQuery;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationRepository;
import com.studentunion.telegrambot.state.BotInteraction;
import com.studentunion.telegrambot.state.BotNavigation;

/** 共享的更新入口。群聊与私聊在读取任何管理状态前隔离，处理器注册表在构造完成后只读。 */
@Component
public final class TelegramUpdateDispatcher {
    private static final Pattern COMMAND = Pattern.compile(
            "^/([a-zA-Z0-9_]{1,32})(?:@[a-zA-Z0-9_]+)?(?:\\s+(.+))?$", Pattern.DOTALL);
    private static final String CANCEL = "cancel";
    private static final String INVALID_BUTTON = "按钮已失效、已使用或不属于您，请重新获取。";

    private final Map<String, BotCommandHandler> commands = new HashMap<>();
    private final Map<String, BotCommandHandler> callbacks = new HashMap<>();
    private final Map<String, BotCommandHandler> steps = new HashMap<>();
    private final List<BotGroupMessageListener> listeners;
    private final BotOperatorExecutor operators;
    private final BotConversationRepository conversations;
    private final BotCallbackRepository tokens;
    private final BotInteraction interactions;

    /** @throws IllegalStateException 重复注册、占用保留命令或声明非法路由 */
    TelegramUpdateDispatcher(List<BotCommandHandler> handlers, List<BotGroupMessageListener> listeners,
            BotOperatorExecutor operators, BotConversationRepository conversations, BotCallbackRepository tokens,
            BotInteraction interactions) {
        this.listeners = List.copyOf(listeners);
        this.operators = operators;
        this.conversations = conversations;
        this.tokens = tokens;
        this.interactions = interactions;
        for (BotCommandHandler handler : handlers) {
            handler.commands().forEach(name -> register(commands, commandName(name), handler));
            handler.callbackActions().forEach(name -> register(callbacks, name, handler));
            handler.conversationSteps().forEach(name -> register(steps, name, handler));
        }
    }

    /** 同步分发一条更新。忽略频道、内联及其他不支持的类型，运行时故障交由传输层决定重试。 */
    public void dispatch(TelegramUpdate update) {
        if (update.message() != null) {
            dispatchMessage(update, update.message());
        } else if (update.callbackQuery() != null) {
            dispatchCallback(update, update.callbackQuery());
        }
    }

    private void dispatchMessage(TelegramUpdate update, TelegramMessage message) {
        if (message.chat().group()) {
            // 群聊绝不进入命令解析器，也不把管理指令作为普通发言计数。
            if (message.text() == null || !message.text().stripLeading().startsWith("/")) {
                listeners.forEach(listener -> listener.onGroupMessage(message));
            }
            return;
        }
        TelegramUser sender = message.from();
        if (sender != null && message.chat().privateWith(sender)) {
            operators.execute(sender.id(), null,
                    operator -> interactions.handle(operator, update, () -> routeInput(operator, message)));
        }
    }

    /** 回首页和取消始终优先，其他输入仍由活跃步骤校验。 */
    private @Nullable String routeInput(TelegramOperator operator, TelegramMessage message) {
        Matcher matcher = COMMAND.matcher(message.text() == null ? "" : message.text().strip());
        String name = matcher.matches() ? matcher.group(1).toLowerCase(Locale.ROOT) : "";
        if ("start".equals(name)) {
            conversations.clear(operator);
        } else if (CANCEL.equals(name)) {
            conversations.clear(operator);
            return "已取消当前对话。已提交的操作不会撤销。";
        }
        Optional<BotConversation> active = "start".equals(name) ? Optional.empty() : conversations.findActive(operator);
        if (active.isPresent()) {
            BotConversation conversation = active.orElseThrow();
            if (BotConfirmation.STEP.equals(conversation.stepType())) {
                return "请点击本次确认按钮，或发送 /cancel 取消。";
            }
            BotCommandHandler handler = steps.get(conversation.stepType());
            if (handler == null) {
                conversations.clear(operator);
                return "该对话步骤已失效，请重新开始。";
            }
            handler.handleConversation(new BotConversationContext(operator, message, conversation));
            return null;
        }

        BotCommandHandler handler = commands.get(name);
        if (handler == null) {
            return "无法识别该命令，请检查后重试。";
        }
        String arguments = matcher.group(2);
        handler.handleCommand(
                new BotCommandContext(operator, message, name, arguments == null ? "" : arguments.strip()));
        return null;
    }

    /** 只接受本人私聊按钮。每次都核验最新权限、令牌归属、时效和消费状态。 */
    private void dispatchCallback(TelegramUpdate update, TelegramCallbackQuery query) {
        TelegramMessage message = query.message();
        if (message == null || !message.chat().privateWith(query.from())) {
            return;
        }
        operators.execute(query.from().id(), query, operator -> interactions.handle(operator, update, () -> {
            String data = query.data();
            if (data == null || !data.startsWith(BotCallbackRepository.PREFIX)) {
                return INVALID_BUTTON;
            }
            String token = data.substring(BotCallbackRepository.PREFIX.length());
            if (!token.matches("[a-zA-Z0-9_-]{1,32}")) {
                return INVALID_BUTTON;
            }
            Optional<BotCallbackAction> action = tokens.consume(operator, token);
            BotCommandHandler handler = action.map(value -> callbacks.get(value.actionType())).orElse(null);
            if (handler == null) {
                return INVALID_BUTTON;
            }
            BotCallbackAction selected = action.orElseThrow();
            // 只有已认领的只读导航可退出当前步骤。普通确认与审核决定分别由处理器核对本轮对话。
            if (BotNavigation.reusable(selected)) {
                conversations.clear(operator);
            }
            handler.handleCallback(new BotCallbackContext(operator, query, message, selected));
            return null;
        }));
    }

    private static String commandName(String name) {
        String key = (name.startsWith("/") ? name.substring(1) : name).toLowerCase(Locale.ROOT);
        if (CANCEL.equals(key) || !key.matches("[a-z0-9_]{1,32}")) {
            throw new IllegalStateException("Telegram 命令非法或已保留：" + name);
        }
        return key;
    }

    private static void register(Map<String, BotCommandHandler> routes, String key, BotCommandHandler handler) {
        if (key.isBlank() || routes.putIfAbsent(key, handler) != null) {
            throw new IllegalStateException("Telegram 路由为空或已重复注册：" + key);
        }
    }
}
