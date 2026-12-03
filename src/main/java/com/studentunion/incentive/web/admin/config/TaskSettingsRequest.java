package com.studentunion.incentive.web.admin.config;

import java.util.Objects;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.application.operations.TaskSettings;
import com.studentunion.incentive.domain.task.TaskRule;

/** 任务目标与奖励按同一个版本提交，省略启停值时保留当前启停决定。 */
public record TaskSettingsRequest(@NotBlank String code, @NotBlank String title, @NotBlank String description,
        @Positive @NotNull Integer targetValue, @Nullable @PositiveOrZero Long rewardPoints,
        @Nullable @PositiveOrZero Long rewardReputation,
        @Nullable Boolean enabled, @Nullable Integer sortOrder, @Nullable @PositiveOrZero Long expectedVersion) {
    /** 生成任务配置和领取用例共用的奖励规则。 */
    public TaskSettings settings() {
        return new TaskSettings(code, title, description, new TaskRule(targetValue,
                Objects.requireNonNullElse(rewardPoints, 0L), Objects.requireNonNullElse(rewardReputation, 0L)),
                enabled, Objects.requireNonNullElse(sortOrder, 0));
    }
}
