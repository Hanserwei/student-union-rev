package com.studentunion.auction;

import java.time.Instant;
import java.util.UUID;

import com.studentunion.shared.domain.DomainEvent;

/**
 * 场次首次上架的事实。直接上架和从待上架状态激活共用此事件，后续编辑不重复通知。
 *
 * @param eventId 本次上架事件的唯一标识，重投时保持不变
 * @param auctionId 已上架的竞拍场次标识
 * @param title 上架时向会员展示的场次标题
 * @param startingPrice 首次出价须达到的整数积分
 * @param endsAt 上架时的 UTC 截止时刻，后续出价可能触发延时
 * @param occurredAt 服务端确认上架的 UTC 时刻，可以早于开拍时刻
 */
public record AuctionActivatedEvent(
        UUID eventId,
        UUID auctionId,
        String title,
        long startingPrice,
        Instant endsAt,
        Instant occurredAt) implements DomainEvent {}
