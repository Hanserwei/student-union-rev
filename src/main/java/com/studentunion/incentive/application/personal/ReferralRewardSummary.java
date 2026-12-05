package com.studentunion.incentive.application.personal;

/**
 * 从本人的已提交邀请奖励流水汇总的历史积分总额。
 *
 * @param earnedPoints 该邀请人账户已入账的邀请奖励整数积分合计，无邀请分录时为零
 */
public record ReferralRewardSummary(long earnedPoints) {}
