package com.studentunion.auction.application.view;

import java.time.Instant;
import java.util.UUID;

/**
 * 成功竞价的回执，其中增量为本次所冻，总额为该会员在本场尚未结算的全部冻结。
 *
 * @param bidId 本次有效出价的唯一标识，用于关联出价记录与积分分录
 * @param bidAmount 服务端已接受的整数积分报价总额，包含本人此前在本场冻结的部分
 * @param incrementalFreezeAmount 本次出价新增冻结的整数积分，等于报价减去本人已有的场内冻结额
 * @param totalFrozenForSession 受理本笔出价后该会员在本场冻结的整数积分总额
 * @param triggeredExtensionSeconds 本次出价实际延长的秒数，未触发延时或预算用尽时为零
 * @param effectiveEndsAt 累计延时后的 UTC 截止时刻，到达该时刻即停止接受出价
 * @param placedAt 服务端受理这次有效出价的 UTC 时刻
 */
public record BidReceipt(
        UUID bidId,
        long bidAmount,
        long incrementalFreezeAmount,
        long totalFrozenForSession,
        int triggeredExtensionSeconds,
        Instant effectiveEndsAt,
        Instant placedAt) {}
