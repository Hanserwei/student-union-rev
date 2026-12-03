package com.studentunion.auction.application.browse;

/** 按当前会员在场次中的实际参与结果筛选。 */
public enum MyAuctionTab {
    /** 所有曾参与场次。 */
    ALL,
    /** 竞价期内仍有冻结的场次。 */
    BIDDING,
    /** 完成扣款的中标场次。 */
    WON,
    /** 完成返还的未中标场次。 */
    LOST
}
