package com.studentunion.incentive;

import java.util.UUID;

import com.studentunion.shared.error.BusinessException;

/** 竞拍事务使用的积分端口。每次资金操作使用持久化的业务幂等键，和场次状态在同一事务提交。 */
public interface PointsAccountPort {

    /** 读取当前快照，尚未开立账户的会员返回三项零余额。 */
    PointsStanding getStanding(UUID userId);

    /**
     * 将本次新增出价差额由可用积分移入冻结积分；同一分录重试保持原结果。
     * @throws BusinessException 金额非正或可用积分不足
     */
    void freezeForAuction(UUID userId, UUID auctionId, UUID bidId, long amount, String idempotencyKey);

    /**
     * 将落标者在场次内的冻结金额全部退回可用积分。
     * @throws BusinessException 金额非正或冻结积分不足
     */
    void refundAuctionFreeze(UUID userId, UUID auctionId, UUID bidId, long amount, String idempotencyKey);

    /**
     * 从中标者冻结余额扣除成交积分，不再动用可用积分。
     * @throws BusinessException 金额非正或冻结积分不足
     */
    void settleAuctionWin(UUID userId, UUID auctionId, UUID bidId, long amount, String idempotencyKey);
}
