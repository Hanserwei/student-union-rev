package com.studentunion.incentive.web.admin.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * 独立启停任务，仅修改指定版本的可领取状态。
 *
 * @param enabled 管理员要求的任务启停状态，关闭后会员不能领取
 * @param expectedVersion 客户端读取目标配置时取得的非负版本号，用于拒绝覆盖并发变更
 */
public record TaskStatusRequest(
        @NotNull Boolean enabled,
        @NotNull @PositiveOrZero Long expectedVersion) {}
