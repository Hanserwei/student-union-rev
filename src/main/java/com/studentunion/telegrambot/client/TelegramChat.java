package com.studentunion.telegrambot.client;

/**
 * 聊天范围由 Telegram 的类型字段决定，未知类型不进入管理路由。
 * @param id 聊天标识，群组通常为负值
 * @param type 原始聊天类型，如 private、group、supergroup 或 channel
 */
public record TelegramChat(long id, String type) {
    /** 仅普通群和超级群可交给群消息监听器。 */
    public boolean group() {
        return "group".equals(type) || "supergroup".equals(type);
    }

    /** 仅发送者本人的私聊可接收操作结果，防止回调指向其他聊天。 */
    public boolean privateWith(TelegramUser sender) {
        return "private".equals(type) && sender.id() > 0 && id == sender.id() && !sender.isBot();
    }
}
