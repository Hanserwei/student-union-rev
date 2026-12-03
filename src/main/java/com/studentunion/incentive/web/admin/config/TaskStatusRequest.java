package com.studentunion.incentive.web.admin.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** 独立启停任务，仅修改指定版本的可领取状态。 */
public record TaskStatusRequest(@NotNull Boolean enabled, @NotNull @PositiveOrZero Long expectedVersion) {}
