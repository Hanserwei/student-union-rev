package com.studentunion.incentive.application.task.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.domain.task.TaskStatus;

/** 本人任务及其领取状态，未同步过的任务以零进度展示。 */
public record TaskView(UUID id, String code, String title, String description, int targetValue, long rewardPoints,
        long rewardReputation, int currentValue, TaskStatus status, @Nullable Instant claimedAt) {}
