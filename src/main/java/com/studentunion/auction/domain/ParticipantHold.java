package com.studentunion.auction.domain;

import java.util.UUID;

/**
 * 到期结算加载的个人冻结快照，关联本人最高出价记录以供流水追溯。
 *
 * @param userId 本场持有该笔冻结担保的会员标识
 * @param bidId 与该会员最高持仓金额匹配的出价记录标识，用于关联交割分录
 * @param frozenPoints 该会员在本场仍被冻结的整数积分，持仓交割或退款后为零
 */
public record ParticipantHold(
        UUID userId,
        UUID bidId,
        long frozenPoints) {}
