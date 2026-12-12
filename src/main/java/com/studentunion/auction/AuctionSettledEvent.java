package com.studentunion.auction;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.DomainEvent;

/**
 * 场次到期交割的结果。空场也会结算，取消退款不产生此事件。
 *
 * @param eventId 本次交割事件的唯一标识，供消费者在重投时去重
 * @param auctionId 已结算的竞拍场次标识
 * @param title 交割时的场次标题
 * @param winnerUserId 获发中标资格的站内会员标识，空场为 null
 * @param winningAmount 中标人实际核销的整数积分，空场为零
 * @param occurredAt 场次与持仓共同记录的 UTC 结算时刻
 */
public record AuctionSettledEvent(
        UUID eventId,
        UUID auctionId,
        String title,
        @Nullable UUID winnerUserId,
        long winningAmount,
        Instant occurredAt) implements DomainEvent {}
