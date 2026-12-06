package com.studentunion.incentive.web.admin.config;

import java.util.Objects;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.application.operations.TaskSettings;
import com.studentunion.incentive.domain.task.TaskRule;

/**
 * 任务目标与奖励按同一个版本提交，省略启停值时保留当前启停决定。
 *
 * @param code 跨任务唯一的运营编码，用于识别累计进度所对应的任务
 * @param title 会员在任务列表中看到的非空白任务名称
 * @param description 面向会员说明任务完成条件的非空白文案
 * @param targetValue 会员领取任务奖励所需达到的正整数累计完成量
 * @param rewardPoints 完成一次任务领取的非负整数积分，省略时为零
 * @param rewardReputation 完成一次任务领取的非负整数信誉值，省略时为零
 * @param enabled 任务是否启用，空值表示新建时启用、修订时保留当前启停决定
 * @param sortOrder 列表展示顺序，数值越小越靠前，省略时新建追加到末尾，编辑保留原值
 * @param expectedVersion 新建配置可省略或传零，整包修订必须提交读取时取得的非负版本号
 */
public record TaskSettingsRequest(
        @NotBlank String code,
        @NotBlank String title,
        @NotBlank String description,
        @Positive @NotNull Integer targetValue,
        @Nullable @PositiveOrZero Long rewardPoints,
        @Nullable @PositiveOrZero Long rewardReputation,
        @Nullable Boolean enabled,
        @Schema(description = "省略时新建追加到任务末尾，编辑保留当前序号。")
        @Nullable @PositiveOrZero Integer sortOrder,
        @Nullable @PositiveOrZero Long expectedVersion) {
    /** 生成任务配置和领取用例共用的奖励规则。 */
    public TaskSettings settings() {
        return new TaskSettings(code, title, description, new TaskRule(targetValue,
                Objects.requireNonNullElse(rewardPoints, 0L), Objects.requireNonNullElse(rewardReputation, 0L)),
                enabled, sortOrder);
    }
}
