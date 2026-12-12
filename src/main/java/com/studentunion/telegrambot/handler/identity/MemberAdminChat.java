package com.studentunion.telegrambot.handler.identity;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotReplies;
import com.studentunion.telegrambot.handler.BotTextFormatter;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackStore;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationStore;

/** 会员治理和调账共用的私聊交互。敏感参数仅交给服务端存储，按钮只携带一次性令牌。 */
@Component
public final class MemberAdminChat {
    private static final String PROMPT = "请回复 1–500 字操作理由，勿含凭据或联系方式。发送 /cancel 可取消。";

    private final TelegramApiClient api;
    private final BotConversationStore conversations;
    private final BotCallbackStore callbacks;

    /** 使用分发器绑定的操作员签发按钮并保存待输入步骤。 */
    public MemberAdminChat(TelegramApiClient api, BotConversationStore conversations, BotCallbackStore callbacks) {
        this.api = api;
        this.conversations = conversations;
        this.callbacks = callbacks;
    }

    /**
     * 命令、回复和按钮均须使用本次更新的角色，不能沿用发起时的权限。
     * @throws ForbiddenException 当前操作员只有审核权限
     */
    public static void requireAdmin(TelegramOperator operator) {
        if (!operator.actor().hasRole(ActorRole.ADMIN)) {
            throw new ForbiddenException("仅管理员可操作会员账号和激励");
        }
    }

    /**
     * 在写入按钮快照或发送摘要前检查理由，非法输入保留当前对话供重新填写。
     * @return 与审计长度约束一致的单行理由
     * @throws BusinessException 无正文、长度不符或疑似包含敏感信息
     */
    public static String reason(@Nullable String input) {
        if (input == null || OperatorText.invalidReason(input)) {
            throw new BusinessException(PROMPT);
        }
        return input.strip();
    }

    /**
     * 提示与输入步骤同时安排，提交后发送失败时只清除本轮步骤。
     * @throws ConflictException 当前操作员已有未完成的输入
     */
    public void requestReason(TelegramOperator operator, BotConversation step, String summary) {
        if (conversations.findActive(operator).isPresent()) {
            throw new ConflictException("请先完成当前对话或发送 /cancel 退出");
        }
        BotReplies.send(api, operator.telegramUserId(), summary + "\n" + PROMPT);
        conversations.save(operator, step);
    }

    /**
     * 只有按钮签发成功才结束理由输入。此前不会执行任何业务写入。
     * @throws com.studentunion.shared.error.ConflictException 同一笔操作已签发过确认按钮
     */
    public void confirmReason(TelegramOperator operator, BotCallbackAction action, String summary) {
        InlineKeyboardButton confirm = button(operator, "确认执行", action);
        conversations.clear(operator);
        send(operator, summary, List.of(List.of(confirm)));
    }

    /**
     * @return 仅当前操作员可用的一次性按钮
     * @throws com.studentunion.shared.error.ConflictException 业务键已被其他按钮使用
     */
    public InlineKeyboardButton button(TelegramOperator operator, String label, BotCallbackAction action) {
        return new InlineKeyboardButton(label, callbacks.issue(operator, action), null);
    }

    /** 会员名称和理由均按纯文本发送，避免被解释为 Telegram 富文本标记。 */
    public void send(TelegramOperator operator, String text, List<List<InlineKeyboardButton>> rows) {
        InlineKeyboardMarkup keyboard = rows.isEmpty() ? null : new InlineKeyboardMarkup(rows);
        BotReplies.send(api, operator.telegramUserId(),
                new TelegramText(BotTextFormatter.truncate(text, 4096), null, keyboard));
    }

    /** 用业务回执替换原确认卡片上的一次性按钮，点击应答仍由分发器统一发送。 */
    public void finish(BotCallbackContext context, String receipt) {
        BotReplies.edit(api, context.message(), new TelegramText(receipt, null, null));
    }
}
