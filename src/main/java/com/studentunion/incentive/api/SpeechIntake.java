package com.studentunion.incentive.api;

import java.time.Instant;
import java.time.LocalDate;

/** 有奖发言的可信采集入口。采集、小时同步与最终日结共享同一套日期锁。 */
public interface SpeechIntake {
    /**
     * 在计数事务内取得日期共享锁，持有至计数提交。已关闭日拒绝新增。
     * @throws com.studentunion.shared.error.ConflictException 已完成当日结算
     */
    void lockForCollection(LocalDate date);

    /** 同一来源的全日累计数兼作单调版本，真实接收时间只用于跨来源排序。 */
    SpeechSyncResult syncSpeechSample(long telegramUserId, LocalDate statDate, int messageCount, Instant sampledAt);
}
