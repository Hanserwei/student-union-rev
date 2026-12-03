package com.studentunion.auction.application.browse;

/** 拍卖大厅按发布状态与实际截止时刻筛选。 */
public enum LobbyTab {
    /** 已开始且仍可受理出价。 */
    ACTIVE,
    /** 已经结算、已经取消或已到截止。 */
    ENDED,
    /** 所有已公布场次。 */
    ALL
}
