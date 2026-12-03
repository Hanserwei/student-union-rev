package com.studentunion.incentive.domain.task;

/** 领取时锁定的服务端目标、积分奖励和信誉奖励。 */
public record TaskRule(int targetValue, long rewardPoints, long rewardReputation) {}
