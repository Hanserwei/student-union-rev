package com.studentunion.auction.api;

import java.util.UUID;

/** 频道发送前复核上架资格，不向通知模块暴露竞价人和管理详情。 */
public interface AuctionBroadcastLookup {
    /** 仅已上架且未到实际截止点的场次可播报，允许提前预告尚未开拍的场次。 */
    boolean isActive(UUID auctionId);
}
