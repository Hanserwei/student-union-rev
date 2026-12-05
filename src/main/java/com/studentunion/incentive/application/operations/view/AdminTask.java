package com.studentunion.incentive.application.operations.view;

import java.util.UUID;

/**
 * 含停用任务及实际已领取人数的运营投影。
 *
 * @param id 任务定义的唯一标识，领取进度按任务与会员共同关联
 * @param code 跨任务唯一的运营编码，用于识别累计进度所对应的任务
 * @param title 会员在任务列表中看到的非空白任务名称
 * @param description 面向会员说明任务完成条件的非空白文案
 * @param targetValue 会员领取任务奖励所需达到的正整数累计完成量
 * @param rewardPoints 完成任务可领取的非负整数积分，零表示无积分奖励
 * @param rewardReputation 完成任务可领取的非负整数信誉值，零表示无信誉奖励
 * @param enabled 是否开放该任务供会员领取，停用后保留已提交的领取记录
 * @param sortOrder 同类运营条目的展示顺序，数值越小越靠前
 * @param claimedCount 已确认领取这项任务奖励的会员人数，排除尚在进行的进度
 * @param version 查询到的持久化版本，用于后续管理写请求的乐观锁核对
 */
public record AdminTask(
        UUID id,
        String code,
        String title,
        String description,
        int targetValue,
        long rewardPoints,
        long rewardReputation,
        boolean enabled,
        int sortOrder,
        long claimedCount,
        long version) {}
