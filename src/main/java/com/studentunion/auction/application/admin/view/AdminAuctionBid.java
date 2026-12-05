package com.studentunion.auction.application.admin.view;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * 出价记录始终保留出价人标识；公开资料已不可见时，昵称与头像为空。
 *
 * @param bidId 本次有效出价的唯一标识，用于关联出价记录与积分分录
 * @param userId 提交这笔出价的站内会员标识，用于关联其公开资料
 * @param displayName 出价会员当前公开昵称，账号无可用公开资料时为空
 * @param avatarUrl 公开资料中的头像地址，未选用头像或资料不可见时为空
 * @param bidAmount 这笔已受理出价的整数积分总额，包含该会员此前在本场冻结的部分
 * @param incrementalFreezeAmount 本次出价新增冻结的整数积分，等于报价减去本人已有的场内冻结额
 * @param triggeredExtensionSeconds 本次出价实际延长的秒数，未触发延时或预算用尽时为零
 * @param placedAt 服务端受理这次有效出价的 UTC 时刻
 */
public record AdminAuctionBid(
        UUID bidId,
        UUID userId,
        @Nullable String displayName,
        @Nullable String avatarUrl,
        long bidAmount,
        long incrementalFreezeAmount,
        int triggeredExtensionSeconds,
        Instant placedAt) {}
