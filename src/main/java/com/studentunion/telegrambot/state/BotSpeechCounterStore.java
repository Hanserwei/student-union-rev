package com.studentunion.telegrambot.state;

import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;

/** 按用户和 UTC 自然日累计群发言。调用方负责选择可计数消息并处理重复投递。 */
public interface BotSpeechCounterStore {
    /** 按采集方提供的计数时刻归日，原子增加一条，乱序写入不会倒退最后计数时刻。 */
    void increment(long telegramUserId, Instant sentAt);

    /**
     * 按统计日、用户标识升序读取有增量的快照。首次传空，续页传上一批末项，可跳过本轮无法同步的用户。
     * @throws IllegalArgumentException 批量非正
     */
    List<BotSpeechCounter> pending(@Nullable BotSpeechCounter after, int limit);

    /** 只确认已成功同步的这份快照。迟到的确认不会覆盖新进度，也不会吞掉在途新增消息。 */
    void markSynced(BotSpeechCounter snapshot);
}
