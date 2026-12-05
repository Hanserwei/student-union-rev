package com.studentunion.auction.application.admin;

import java.util.UUID;
import com.studentunion.auction.domain.AuctionStatus;

/**
 * 场次写入后的标识、状态和持久化版本，可用于下一次变更。
 *
 * @param auctionId 出价、持仓和资格发放共同归属的拍卖场次标识
 * @param status 拍卖场次的生命周期状态，决定能否开放出价或办理交割
 * @param version 场次的持久化版本，后续管理写请求须原样回传
 */
public record AuctionChangeReceipt(
        UUID auctionId,
        AuctionStatus status,
        long version) {}
