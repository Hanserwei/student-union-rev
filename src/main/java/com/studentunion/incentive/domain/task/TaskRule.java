package com.studentunion.incentive.domain.task;

/**
 * 领取时锁定的服务端目标、积分奖励和信誉奖励。
 *
 * @param targetValue 会员领取任务奖励所需达到的正整数累计完成量
 * @param rewardPoints 完成任务可领取的非负整数积分，零表示无积分奖励
 * @param rewardReputation 完成任务可领取的非负整数信誉值，零表示无信誉奖励
 */
public record TaskRule(
        int targetValue,
        long rewardPoints,
        long rewardReputation) {}
