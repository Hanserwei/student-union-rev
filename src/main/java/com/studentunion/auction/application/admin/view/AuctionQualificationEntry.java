package com.studentunion.auction.application.admin.view;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 已结算场次实际发放的资格，每场至多一笔。
 *
 * @param id 中标资格发放台账项的唯一标识
 * @param auctionId 出价、持仓和资格发放共同归属的拍卖场次标识
 * @param userId 实际获发本场中标资格的会员标识
 * @param qualificationCode 发给中标会员的资格编码，供授权和台账查询使用
 * @param qualificationName 发放时登记的中标资格展示名称
 * @param auctionTitle 中标场次标题
 * @param username 中标会员当前用户名，仅在后台投影展示
 * @param displayName 中标会员当前昵称
 * @param grantedAt 中标资格随交割事务发放的 UTC 时刻
 */
public record AuctionQualificationEntry(
        UUID id,
        UUID auctionId,
        UUID userId,
        String qualificationCode,
        String qualificationName,
        @Schema(accessMode = Schema.AccessMode.READ_ONLY) String auctionTitle,
        @Schema(accessMode = Schema.AccessMode.READ_ONLY) String username,
        @Schema(accessMode = Schema.AccessMode.READ_ONLY) String displayName,
        Instant grantedAt) {}
