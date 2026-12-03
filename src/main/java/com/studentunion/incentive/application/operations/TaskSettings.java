package com.studentunion.incentive.application.operations;

import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.domain.task.TaskRule;

/** 一次整包任务修订。省略启停决定时延续已存状态，新建任务默认启用。 */
public record TaskSettings(String code, String title, String description, TaskRule rule,
        @Nullable Boolean enabled, int sortOrder) {}
