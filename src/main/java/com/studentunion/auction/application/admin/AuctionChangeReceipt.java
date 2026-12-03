package com.studentunion.auction.application.admin;

import java.util.UUID;
import com.studentunion.auction.domain.AuctionStatus;

/** 场次写入后的标识、状态和持久化版本，可用于下一次变更。 */
public record AuctionChangeReceipt(UUID auctionId, AuctionStatus status, long version) {}
