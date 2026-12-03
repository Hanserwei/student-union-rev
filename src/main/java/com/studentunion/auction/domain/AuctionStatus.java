package com.studentunion.auction.domain;

/** 已发布场次的生命周期；ACTIVE 的实际可竞价性还取决于开始和截止时刻。 */
public enum AuctionStatus {
    /** 预告。 */
    SCHEDULED,
    /** 已启用。 */
    ACTIVE,
    /** 资金及资格已结算。 */
    SETTLED,
    /** 场次取消。 */
    CANCELLED
}
