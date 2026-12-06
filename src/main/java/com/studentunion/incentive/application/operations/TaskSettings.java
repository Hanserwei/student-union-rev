package com.studentunion.incentive.application.operations;

import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.domain.task.TaskRule;

/**
 * 一次整包任务修订。省略启停决定时延续已存状态，新建任务默认启用。
 *
 * @param code 跨任务唯一的运营编码，用于识别累计进度所对应的任务
 * @param title 会员在任务列表中看到的非空白任务名称
 * @param description 面向会员说明任务完成条件的非空白文案
 * @param rule 同一次领取所依据的累计完成门槛、积分及信誉奖励
 * @param enabled 任务是否启用，空值表示新建时启用、修订时保留当前启停决定
 * @param sortOrder 同类运营条目的展示顺序，数值越小越靠前
 */
public record TaskSettings(
        String code,
        String title,
        String description,
        TaskRule rule,
        @Nullable Boolean enabled,
        @Nullable Integer sortOrder) {}
