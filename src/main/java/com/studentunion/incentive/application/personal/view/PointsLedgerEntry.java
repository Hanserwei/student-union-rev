package com.studentunion.incentive.application.personal.view;

import java.time.Instant;
import java.util.UUID;

/**
 * 个人积分流水展示金额、变动后余额和用途，内部幂等键仅供服务端核账。
 *
 * @param id 积分账本中该笔不可变分录的标识
 * @param entryType 产生此笔积分变动的业务类型，区分奖励、冻结、交割与人工订正等来源
 * @param availableDelta 本笔对可用积分的有符号变动量，负数表示转出或扣减
 * @param frozenDelta 本笔对冻结积分的有符号变动量，正数为追加担保，负数为释放或核销
 * @param availableBalanceAfter 本笔入账完成时账户的非负可用整数积分
 * @param frozenBalanceAfter 本笔入账完成时账户尚作担保的非负整数积分
 * @param referenceType 业务来源类别，与来源标识一起定位产生本笔分录的业务事实
 * @param referenceId 产生本笔分录的业务对象标识，按来源类别解释
 * @param description 向会员说明本笔积分收支来源的业务文案
 * @param occurredAt 本笔记账所对应业务事实的 UTC 发生时刻
 */
public record PointsLedgerEntry(
        UUID id,
        String entryType,
        long availableDelta,
        long frozenDelta,
        long availableBalanceAfter,
        long frozenBalanceAfter,
        String referenceType,
        UUID referenceId,
        String description,
        Instant occurredAt) {}
