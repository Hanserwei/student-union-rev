package com.studentunion.telegrambot.handler;

import java.util.List;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramPhotoSize;
import com.studentunion.telegrambot.state.BotConversation;

/**
 * 活跃对话的本轮输入，除首页和取消命令外优先于普通私聊命令。
 * @param operator 经过本次身份核验的操作员
 * @param message 本轮输入，非文本消息的正文可为空
 * @param conversation 属于该操作员且未过期的步骤及业务快照
 */
public record BotConversationContext(TelegramOperator operator, TelegramMessage message, BotConversation conversation) {
    /**
     * 将后续文字输入关联到发起交互的 Bot 卡片，只保存编辑所需的编号和照片尺寸。
     * 命令启动时尚无 Bot 消息，仍走新发路径。业务快照与按钮原始载荷隔离。
     */
    public static BotConversation prompted(BotConversation step, @Nullable TelegramMessage original) {
        if (original == null || !(step.payload() instanceof ObjectNode data)) {
            return step;
        }
        ObjectNode snapshot = data.deepCopy().put("panelId", original.messageId());
        List<TelegramPhotoSize> sizes = original.photo();
        if (sizes != null && !sizes.isEmpty()) {
            TelegramPhotoSize size = sizes.getLast();
            snapshot.put("panelWidth", size.width()).put("panelHeight", size.height());
        }
        return new BotConversation(step.stepType(), snapshot);
    }

    /**
     * 按当前双重身份绑定的步骤恢复可编辑的原卡片，聊天标识只取自本次已鉴权私聊。
     * @return 旧步骤或命令输入没有原卡片时为空，绝不尝试编辑用户发来的消息
     */
    public @Nullable TelegramMessage panel() {
        JsonNode data = conversation.payload();
        if (!data.hasNonNull("panelId")) {
            return null;
        }
        List<TelegramPhotoSize> sizes = data.hasNonNull("panelWidth")
                ? List.of(new TelegramPhotoSize(data.required("panelWidth").intValue(),
                        data.required("panelHeight").intValue()))
                : null;
        return new TelegramMessage(data.required("panelId").longValue(), message.chat(), null, 0, null, sizes);
    }
}
