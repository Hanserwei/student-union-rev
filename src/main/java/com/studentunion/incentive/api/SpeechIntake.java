package com.studentunion.incentive.api;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** 有奖发言的可信采集入口。采集、小时同步与最终日结共享同一套日期锁。 */
public interface SpeechIntake {
    /**
     * 在计数事务内取得日期共享锁，持有至计数提交。已关闭日拒绝新增。
     * @throws com.studentunion.shared.error.ConflictException 已完成当日结算
     */
    void lockForCollection(LocalDate date);

    /**
     * 复核日结事务内的一页最终读数，包含没有新增发言的来源。只返回实际接纳或已覆盖的来源标识。
     * @param date 正在结算的 UTC 统计日
     * @param samples 同一统计日按来源去重的完整计数
     * @return 可由采集方在同一事务内确认进度的来源，已关账时为空
     * @throws com.studentunion.shared.error.BusinessException 采样数量或时刻不合法
     */
    Set<Long> syncSettlementPage(LocalDate date, List<SpeechCounterSample> samples);

    /** 同一来源的全日累计数兼作单调版本，真实接收时间只用于跨来源排序。 */
    SpeechSyncResult syncSpeechSample(long telegramUserId, LocalDate statDate, int messageCount, Instant sampledAt);
}
