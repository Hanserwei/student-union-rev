package com.studentunion.telegrambot.handler.common;

import java.util.ArrayList;
import java.util.HashMap;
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
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;

import static com.studentunion.telegrambot.testsupport.BotTestOperators.operator;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 用真实回复中的令牌找回处理器签发的动作，避免测试自行拼装与实际按钮不一致的业务参数。 */
public final class BotCommandChat {
    /** 同一绑定失去管理员权限后的角色快照。 */
    public static final TelegramOperator REVIEWER = operator(81);
    /** 同时持有管理员与审核员角色，验证管理员路径优先。 */
    public static final TelegramOperator ADMIN = new TelegramOperator(REVIEWER.userId(), "admin_user", "站内管理员",
            new CurrentUser(REVIEWER.userId().toString(), Set.of(ActorRole.ADMIN, ActorRole.REVIEWER)), 81);
    private static final TelegramUser SENDER = new TelegramUser(81, false, "external_name");
    private static final TelegramChat CHAT = new TelegramChat(SENDER.id(), "private");

    private final TelegramApiClient api = mock();
    private final BotCallbackRepository callbacks = mock();
    private final Map<String, BotCallbackAction> actions = new HashMap<>();
    private final List<TelegramText> messages = new ArrayList<>();

    /** 纯文本与键盘消息通过同一出口记录，只接收发往测试操作者本人的回复。 */
    public BotCommandChat() {
        when(api.sendMessage(eq(CHAT.id()), anyString())).thenCallRealMethod();
        when(api.sendMessage(eq(CHAT.id()), any(TelegramText.class))).thenAnswer(call -> {
            TelegramText message = call.getArgument(1);
            messages.add(message);
            return input(message.text());
        });
        when(api.editMessageText(any(), any())).thenAnswer(call -> {
            TelegramText message = call.getArgument(1);
            messages.add(message);
            return input(message.text());
        });
        when(callbacks.issue(any(), any())).thenAnswer(call -> {
            String token = BotCallbackRepository.PREFIX + actions.size();
            actions.put(token, call.getArgument(1));
            return token;
        });
    }

    /** 模拟已由分发器去掉斜线及首尾空白的私聊命令。 */
    public static BotCommandContext command(TelegramOperator operator, String line) {
        String[] parts = line.split(" ", 2);
        return new BotCommandContext(operator, input("/" + line), parts[0], parts.length == 1 ? "" : parts[1]);
    }

    /** 空正文代表在对话中收到非文本消息。 */
    public static TelegramMessage input(@Nullable String text) {
        return new TelegramMessage(42, CHAT, SENDER, 100, text);
    }

    /** 按钮原消息来自机器人，处理身份来自本次点击。 */
    public BotCallbackContext click(TelegramOperator operator, String label) {
        InlineKeyboardButton button = button(label);
        var original = new TelegramMessage(1, CHAT, new TelegramUser(99, true, null), 100, last().text());
        var query = new TelegramCallbackQuery("q", SENDER, original, button.callbackData());
        return new BotCallbackContext(operator, query, original, action(label));
    }

    /** 测试用出站端口，不访问 Telegram。 */
    public TelegramApiClient api() {
        return api;
    }

    /** 测试用回调存储，用于核对令牌与动作映射。 */
    public BotCallbackRepository callbacks() {
        return callbacks;
    }

    /** 返回最近一次回复的内容和完整键盘。 */
    public TelegramText last() {
        return messages.getLast();
    }

    /** 保留键盘中的显示顺序，无键盘时返回空列表。 */
    public List<InlineKeyboardButton> buttons() {
        return last().replyMarkup() == null
                ? List.of()
                : last().replyMarkup().inlineKeyboard().stream().flatMap(List::stream).toList();
    }

    /** 找出最近一条回复中指定文字的按钮。 */
    public InlineKeyboardButton button(String label) {
        return buttons().stream().filter(button -> button.text().equals(label)).findFirst()
                .orElseThrow(() -> new AssertionError("未找到按钮：" + label));
    }

    /** 通过最近一条回复的按钮还原服务端快照。 */
    public BotCallbackAction action(String label) {
        return Objects.requireNonNull(actions.get(button(label).callbackData()), "未签发该按钮对应的动作");
    }
}
