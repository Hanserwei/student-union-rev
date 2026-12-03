package com.studentunion.incentive.domain.task;

import java.util.UUID;

/** 一项任务在一个会员名下只产生一条进度及一次领取权。 */
public record TaskProgressId(UUID userId, UUID taskId) {}
