package com.studentunion.incentive.domain.task;

import java.util.UUID;

/**
 * 一项任务在一个会员名下只产生一条进度及一次领取权。
 *
 * @param userId 累计任务进度并有权领取奖励的会员标识
 * @param taskId 与会员共同确定唯一进度记录的任务定义标识
 */
public record TaskProgressId(UUID userId, UUID taskId) {}
