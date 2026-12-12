package com.studentunion.incentive.api;

import java.time.Instant;
import java.util.UUID;

/**
 * 仅供核对积分去向的分录摘要，不传递调账原因、业务键或来源对象。
 *
 * @param id 不可变积分分录的标识，可与人工调账回执核对
 * @param entryType 积分变动的业务类型
 * @param availableDelta 可用积分的有符号变动量，扣减或转入冻结时为负
 * @param frozenDelta 冻结积分的有符号变动量，解冻或交割核销时为负
 * @param occurredAt 本笔变动发生的 UTC 时刻
 */
public record PointsLedgerSummary(
        UUID id,
        String entryType,
        long availableDelta,
        long frozenDelta,
        Instant occurredAt) {}
