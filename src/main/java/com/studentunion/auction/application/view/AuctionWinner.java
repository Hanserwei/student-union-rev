package com.studentunion.auction.application.view;


/**
 * 完成扣款的公开中标结果，不含会员标识。
 *
 * @param bidder 已获发中标资格的会员公开资料，昵称经过脱敏
 * @param qualification 本场交割实际发给中标会员的资格及发放时刻
 */
public record AuctionWinner(PublicBidder bidder, Qualification qualification) {}
