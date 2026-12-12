package com.studentunion.auction.api;

import java.util.UUID;

/**
 * 场次上架或到期交割的写入回执。
 *
 * @param auctionId 已成功变更的场次标识
 * @param status 上架后的 ACTIVE 或交割后的 SETTLED
 * @param version 本次保存后的场次版本，可用于下一次操作
 */
public record AuctionChangeSnapshot(
        UUID auctionId,
        String status,
        long version) {}
