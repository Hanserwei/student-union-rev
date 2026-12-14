package com.studentunion.telegrambot.state;

import java.util.Optional;

import com.studentunion.identity.TelegramOperator;

/** 每位 Telegram 用户最多一个待输入步骤，步骤由处理器显式推进或结束。 */
public interface BotConversationRepository {
    /**
     * 开始新的步骤，或在同一私聊事务内推进已读取的版本并续期。
     * @throws com.studentunion.shared.error.ConflictException 步骤已被其他操作替换、结束或到期
     */
    void save(TelegramOperator operator, BotConversation conversation);

    /** 返回当前账号尚未过期的步骤，不因读取而续期。 */
    Optional<BotConversation> findActive(TelegramOperator operator);

    /** 幂等结束当前账号的步骤，供处理完成或取消时调用。 */
    void clear(TelegramOperator operator);
}
