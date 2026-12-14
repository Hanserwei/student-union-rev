package com.studentunion.telegrambot.handler.ops;

import java.util.List;

import org.springframework.stereotype.Component;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotConfirmation;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationRepository;

/** 运维理由与执行确认分开认领，防止并发回复签发多张清理或重投确认卡。 */
@Component
final class OpsReasonStep {
    static final String STEP = "ops.reason";
    static final String CONFIRM = "ops.confirm";

    private final BotConversationRepository conversations;
    private final BotCallbackRepository callbacks;
    private final BotCardPresenter presenter;

    OpsReasonStep(BotConversationRepository conversations, BotCallbackRepository callbacks,
            BotCardPresenter presenter) {
        this.conversations = conversations;
        this.callbacks = callbacks;
        this.presenter = presenter;
    }

    /**
     * 原按钮已经被分发器消费。为回复单独保留一次认领机会，令牌只在服务端的步骤中使用。
     * @throws ConflictException 正在等待其他输入，避免覆盖目标使下一条回复执行错误操作
     */
    void begin(BotCallbackContext context, String prompt) {
        TelegramOperator operator = context.operator();
        BotCallbackAction action = context.action();
        if (conversations.findActive(operator).isPresent()) {
            throw new ConflictException("请先完成当前对话或发送 /cancel 退出");
        }
        String token = callbacks.issue(operator, action).substring(BotCallbackRepository.PREFIX.length());
        // 提示发送失败时不能留下待执行步骤，否则下一条无关文本就可能触发销毁。
        presenter.show(operator, context.message(), prompt);
        var step = new BotConversation(STEP, JsonNodeFactory.instance.objectNode().put("token", token));
        conversations.save(operator, BotConversationContext.prompted(step, context.message()));
    }

    /**
     * 原子认领输入令牌。有效回复继续推进到待确认，令牌失效时只能重新发起。
     * @throws ConflictException 已有其他回复认领本次操作或令牌过期
     */
    BotCallbackAction claim(TelegramOperator operator, BotConversation conversation) {
        String token = conversation.payload().path("token").stringValue("");
        // 令牌和步骤有独立的有效期。令牌过期也要退出旧步骤，复查时若已取消或切换对话则停止。
        if (conversations.findActive(operator).filter(conversation::equals).isEmpty()) {
            throw new ConflictException("本次运维对话已结束");
        }
        return callbacks.consume(operator, token).orElseThrow(() -> {
            conversations.clear(operator);
            return new ConflictException("运维请求已处理或过期");
        });
    }

    /** 独立提交的运维批次同样须在私聊事务提交前核对本轮授权。 */
    void claimConfirmation(BotCallbackContext context) {
        BotConfirmation.claim(conversations, context);
    }

    /** 按钮只暴露随机令牌，目标和理由均取自本次已认领的回复。 */
    void confirm(BotConversationContext context, BotCallbackAction action, String reason, String impact) {
        TelegramOperator operator = context.operator();
        ObjectNode data = JsonNodeFactory.instance.objectNode()
                .put("operation", action.actionType()).put("reason", reason);
        data.set("target", action.payload());
        BotCallbackAction pending = BotConfirmation.prepare(conversations, operator,
                new BotCallbackAction(CONFIRM, data, null, null));
        String token = callbacks.issue(operator, pending);
        var button = new InlineKeyboardButton("确认执行", token, null);
        var keyboard = new InlineKeyboardMarkup(List.of(List.of(button)));
        presenter.show(operator, context.panel(),
                new TelegramText(impact + "\n原因已收录，确认后执行。发送 /cancel 可取消。", null, keyboard));
    }
}
