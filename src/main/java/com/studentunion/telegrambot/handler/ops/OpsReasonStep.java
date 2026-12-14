package com.studentunion.telegrambot.handler.ops;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotConfirmation;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationRepository;

/** 运维理由与执行确认分开认领，防止并发回复签发多张清理或重投确认卡。 */
@Component
final class OpsReasonStep {
    static final String STEP = "ops.reason";
    static final String CONFIRM = "ops.confirm";

    private final BotConversationRepository conversations;
    private final BotCardPresenter presenter;

    OpsReasonStep(BotConversationRepository conversations, BotCardPresenter presenter) {
        this.conversations = conversations;
        this.presenter = presenter;
    }

    /**
     * 原按钮已消费，只在当前对话保留操作和目标。步骤的时效与版本由会话仓储统一检查。
     * @throws ConflictException 正在等待其他输入，避免覆盖目标使下一条回复执行错误操作
     */
    void begin(BotCallbackContext context, String prompt) {
        TelegramOperator operator = context.operator();
        BotCallbackAction action = context.action();
        if (conversations.findActive(operator).isPresent()) {
            throw new ConflictException("请先完成当前对话或发送 /cancel 退出");
        }
        ObjectNode data = JsonNodeFactory.instance.objectNode().put("operation", action.actionType());
        data.set("target", action.payload().deepCopy());
        var step = new BotConversation(STEP, data);
        presenter.show(operator, context.message(), prompt);
        conversations.save(operator, BotConversationContext.prompted(step, context.message()));
    }

    /**
     * 分发器已锁定输入步骤，后续签发确认卡时按原 step_id 推进。旧格式只有临时令牌，必须重新发起。
     * @throws ConflictException 升级前的输入步骤缺少目标快照
     */
    BotCallbackAction operation(BotConversationContext context) {
        JsonNode data = context.conversation().payload();
        if (!data.hasNonNull("operation") || !data.hasNonNull("target")) {
            conversations.clear(context.operator());
            throw new ConflictException("旧运维请求已失效，请重新发起");
        }
        return new BotCallbackAction(data.required("operation").asString(), data.required("target"), null, null);
    }

    /** 独立提交的运维批次同样须在私聊事务提交前核对本轮授权。 */
    void claimConfirmation(BotCallbackContext context) {
        BotConfirmation.claim(conversations, context);
    }

    /** 用本轮步骤保存的业务参数签发唯一可点击的确认动作，卡片不回显理由。 */
    BotCallbackAction confirm(TelegramOperator operator, BotCallbackAction action, String reason) {
        ObjectNode data = JsonNodeFactory.instance.objectNode()
                .put("operation", action.actionType()).put("reason", reason);
        data.set("target", action.payload());
        return BotConfirmation.prepare(conversations, operator, new BotCallbackAction(CONFIRM, data, null, null));
    }
}
