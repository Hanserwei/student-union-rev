package com.studentunion.telegrambot.state;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.jspecify.annotations.Nullable;

/** 按用户和 UTC 自然日累计群发言。外部消息通过 collect 持久去重，原始计数仅用于受控快照验证。 */
public interface BotSpeechCounterRepository {
    /** 按采集方提供的计数时刻归日，原子增加一条，乱序写入不会倒退最后计数时刻。 */
    void increment(long telegramUserId, Instant sentAt);

    /**
     * 按统计日、用户标识升序读取有增量的快照。首次传空，续页传上一批末项，可跳过本轮无法同步的用户。
     * @throws IllegalArgumentException 批量非正
     */
    List<BotSpeechCounter> pending(@Nullable BotSpeechCounter after, int limit);

    /** 只确认已成功同步的这份快照。迟到的确认不会覆盖新进度，也不会吞掉在途新增消息。 */
    void markSynced(BotSpeechCounter snapshot);

    /** 按群内消息号持久认领并累计，同一投递跨实例、跨日也只计一次。 */
    void collect(GroupSpeechMessage message);

    /** 日结按用户标识续读当日全部未归档来源，已同步的计数也需要重新核验会员归属。 */
    List<BotSpeechCounter> settlementPage(LocalDate day, long afterUser, int limit);

    /** 仅供日期排他锁内的日结调用，批量确认已接纳的最终读数。 */
    void markFinalCounts(LocalDate day, Set<Long> accepted);

    /** 返回尚未跟随榜单一起归档的统计日。 */
    Set<LocalDate> openDays(LocalDate before);

    /** 只在日结事务中归档整日计数，未绑定等跳过项保留真实确认数。 */
    void finishDay(LocalDate day);
}
