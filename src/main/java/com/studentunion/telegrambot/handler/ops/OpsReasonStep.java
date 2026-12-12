package com.studentunion.telegrambot.handler.ops;

import java.util.Optional;

import org.springframework.stereotype.Component;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackStore;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationStore;

/** 运维回复本身会触发写入。对话读取和清理分开执行，需再用一次性令牌防止并发回复重复清理或重投。 */
@Component
final class OpsReasonStep {
    static final String STEP = "ops.reason";

    private final BotConversationStore conversations;
    private final BotCallbackStore callbacks;
    private final TelegramApiClient api;

    OpsReasonStep(BotConversationStore conversations, BotCallbackStore callbacks, TelegramApiClient api) {
        this.conversations = conversations;
        this.callbacks = callbacks;
        this.api = api;
    }

    /**
     * 原按钮已经被分发器消费。为回复单独保留一次认领机会，令牌只在服务端的步骤中使用。
     * @throws ConflictException 正在等待其他输入，避免覆盖目标使下一条回复执行错误操作
     */
    void begin(TelegramOperator operator, BotCallbackAction action, String prompt) {
        if (conversations.findActive(operator).isPresent()) {
            throw new ConflictException("请先完成当前对话或发送 /cancel 退出");
        }
        String token = callbacks.issue(operator, action).substring(BotCallbackStore.PREFIX.length());
        // 提示发送失败时不能留下待执行步骤，否则下一条无关文本就可能触发销毁。
        api.sendMessage(operator.telegramUserId(), prompt);
        conversations.save(operator,
                new BotConversation(STEP, JsonNodeFactory.instance.objectNode().put("token", token)));
    }

    /**
     * 原子认领后先结束对话，业务冲突或发送回执失败都不能把下一条消息当作再次执行的理由。
     * @throws ConflictException 已有其他回复认领本次操作或令牌过期
     */
    BotCallbackAction claim(TelegramOperator operator, BotConversation conversation) {
        String token = conversation.payload().path("token").stringValue("");
        // 令牌和步骤有独立的有效期。令牌过期也要退出旧步骤，复查时若已取消或切换对话则停止。
        if (conversations.findActive(operator).filter(conversation::equals).isEmpty()) {
            throw new ConflictException("本次运维对话已结束");
        }
        Optional<BotCallbackAction> action = callbacks.consume(operator, token);
        conversations.clear(operator);
        return action.orElseThrow(() -> new ConflictException("运维请求已处理或过期"));
    }
}
