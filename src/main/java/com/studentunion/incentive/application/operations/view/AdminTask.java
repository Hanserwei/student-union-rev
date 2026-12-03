package com.studentunion.incentive.application.operations.view;

import java.util.UUID;

/** 含停用任务及实际已领取人数的运营投影。 */
public record AdminTask(UUID id, String code, String title, String description, int targetValue,
        long rewardPoints, long rewardReputation, boolean enabled, int sortOrder, long claimedCount, long version) {}
