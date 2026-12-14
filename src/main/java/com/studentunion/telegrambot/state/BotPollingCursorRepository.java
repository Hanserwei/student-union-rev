package com.studentunion.telegrambot.state;

/** 按不含令牌的 Bot 别名保存最后成功处理的更新序号。 */
public interface BotPollingCursorRepository {
    /** 返回下一次拉取的起点，未确认过更新或长期空闲时返回零。 */
    long nextOffset(String botKey);

    /** 同一代内拒绝倒退游标，长期空闲后从实际收到的第一条更新开始新一代。调用方必须依 Telegram 返回顺序逐条分发成功后确认。 */
    void advance(String botKey, long updateId);
}
