package com.studentunion.auction.application.view;


/** 完成扣款的公开中标结果，不含会员标识。 */
public record AuctionWinner(PublicBidder bidder, Qualification qualification) {}
