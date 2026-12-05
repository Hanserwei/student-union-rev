package com.studentunion.incentive.application.task.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.domain.task.TaskStatus;

/**
 * 本人任务及其领取状态，未同步过的任务以零进度展示。
 *
 * @param id 任务定义的唯一标识，领取进度按任务与会员共同关联
 * @param code 跨任务唯一的运营编码，用于识别累计进度所对应的任务
 * @param title 会员在任务列表中看到的非空白任务名称
 * @param description 面向会员说明任务完成条件的非空白文案
 * @param targetValue 会员领取任务奖励所需达到的正整数累计完成量
 * @param rewardPoints 完成任务可领取的非负整数积分，零表示无积分奖励
 * @param rewardReputation 完成任务可领取的非负整数信誉值，零表示无信誉奖励
 * @param currentValue 本人在该任务上累计记录的非负完成量，用于与领取门槛比较
 * @param status 本人进度按现行任务规则得出的状态，区分进行中、可领取和已领取
 * @param claimedAt 本人成功领取该任务的 UTC 时刻，尚未领取时为空
 */
public record TaskView(
        UUID id,
        String code,
        String title,
        String description,
        int targetValue,
        long rewardPoints,
        long rewardReputation,
        int currentValue,
        TaskStatus status,
        @Nullable Instant claimedAt) {}
