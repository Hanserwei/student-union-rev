package com.studentunion.incentive.web.admin.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * 四级徽章的可编辑资料；编码和级别由服务端固定。
 *
 * @param name 展示给会员的徽章名称
 * @param description 向会员说明该徽章含义的运营文案
 * @param requiredReputation 解锁该级徽章所需的最低整数信誉，首级为零，后续级别严格递增
 * @param iconKey 客户端定位该级徽章图标的资源键
 * @param enabled 是否在会员徽章目录及等级进度中展示此级徽章
 * @param expectedVersion 客户端读取目标配置时取得的非负版本号，用于拒绝覆盖并发变更
 */
public record BadgeSettingsRequest(
        @NotBlank String name,
        @NotBlank String description,
        @NotNull @PositiveOrZero Long requiredReputation,
        @NotBlank String iconKey,
        @NotNull Boolean enabled,
        @NotNull @PositiveOrZero Long expectedVersion) {}
