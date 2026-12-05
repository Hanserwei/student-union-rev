package com.studentunion.incentive.application.ledger.view;

import java.time.Instant;
import java.util.UUID;

/**
 * 不可变信誉流水。差额为有符号值，余额为该笔分录入账后的结果。
 *
 * @param id 信誉账本中该笔不可变分录的标识
 * @param eventType 触发信誉变更的业务类型，可区分奖励与人工增减
 * @param delta 本笔对信誉的有符号整数变动量，负数为扣减
 * @param balanceAfter 本笔入账后账户的非负整数信誉余额
 * @param referenceType 业务来源类别，与来源标识一起定位产生本笔分录的业务事实
 * @param referenceId 产生本笔分录的业务对象标识，按来源类别解释
 * @param description 向核账人员说明本次信誉变动来源的业务文案
 * @param occurredAt 本笔记账所对应业务事实的 UTC 发生时刻
 */
public record ReputationEntry(
        UUID id,
        String eventType,
        long delta,
        long balanceAfter,
        String referenceType,
        UUID referenceId,
        String description,
        Instant occurredAt) {}
