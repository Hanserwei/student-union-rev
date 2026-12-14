package com.studentunion.telegrambot.handler;

import java.util.UUID;

import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationRepository;

/** 写入确认沿用私聊的双身份、步骤版本和过期时间。单次按钮只有在原对话仍处于同一轮确认时才有效。 */
public final class BotConfirmation {
    static final String STEP = "pending.confirmation";
    private static final String ID = "confirmationId";

    private BotConfirmation() {}

    /**
     * 在签发按钮的同一事务中将输入推进至待确认。即使再次提交完全相同的内容，也生成独立的确认标识。
     * @return 交给回调仓储的一次性动作，客户端仍只收到随机令牌
     * @throws ConflictException 输入步骤已过期、被取消或替换
     */
    public static BotCallbackAction prepare(BotConversationRepository conversations, TelegramOperator operator,
            BotCallbackAction action) {
        if (!(action.payload() instanceof ObjectNode payload)) {
            throw new ConflictException("缺少待确认的操作参数");
        }
        ObjectNode data = payload.deepCopy().put(ID, UUID.randomUUID().toString());
        var confirmation = new BotCallbackAction(action.actionType(), data, action.expectedVersion(),
                action.idempotencyKey());
        conversations.save(operator, snapshot(confirmation));
        return confirmation;
    }

    /**
     * 在私聊锁内逐项核对动作、业务参数、本轮标识、原版本和幂等键。只结束匹配的步骤，
     * 过期或升级前签发的按钮不能清除新对话。暂时性故障随业务事务一起回滚，原更新仍可重试。
     * @throws ConflictException 操作已取消、过期或与当前确认不一致
     */
    public static void claim(BotConversationRepository conversations, BotCallbackContext context) {
        BotCallbackAction action = context.action();
        if (!action.payload().hasNonNull(ID)
                || conversations.findActive(context.operator()).filter(snapshot(action)::equals).isEmpty()) {
            throw new ConflictException("确认已失效，请重新发起操作");
        }
        conversations.clear(context.operator());
    }

    private static BotConversation snapshot(BotCallbackAction action) {
        ObjectNode data = JsonNodeFactory.instance.objectNode().put("action", action.actionType())
                .put("idempotencyKey", action.idempotencyKey());
        // JSONB 回读可能把较小的 long 解析成 int，版本按十进制文本保存以便进行严格的快照比较。
        if (action.expectedVersion() != null) {
            data.put("expectedVersion", action.expectedVersion().toString());
        }
        data.set("target", action.payload().deepCopy());
        return new BotConversation(STEP, data);
    }
}
