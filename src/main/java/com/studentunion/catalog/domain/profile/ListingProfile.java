package com.studentunion.catalog.domain.profile;

import java.time.LocalDate;
import java.util.Objects;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.CatalogValues;

/**
 * 一次核验覆盖的公开资料快照。年龄可在草稿中暂缺，负面核验和年龄未知都不能通过发布守卫。
 *
 * @param stageName 档案对外展示的花名
 * @param landmark 供访客辨认位置的公开地标文案
 * @param profileSummary 用于档案公开介绍的摘要文案
 * @param age 主体填报的周岁年龄，提供时至少 18 岁，草稿可为空，核验通过前必须补齐
 * @param serviceDescription 随档案一同送审的服务说明，供详情页展示
 * @param verifiedBadge 当前公开资料是否展示认证徽标，人工合规核验另行记录
 * @param heightCm 获准展示的身高（厘米），必须为正整数，未提供时为空
 * @param weightDescription 获准展示的体重描述，最多 80 个 Unicode 码点，未提供时为空
 * @param cupDescription 获准展示的罩杯描述，最多 40 个 Unicode 码点，未提供时为空
 * @param publicVerifiedOn 获准公开的认证日历日期，不含时刻或时区，未提供时为空
 */
public record ListingProfile(
        @NotBlank String stageName,
        @NotNull String landmark,
        @NotNull String profileSummary,
        @Min(18) @Nullable Integer age,
        @NotNull String serviceDescription,
        boolean verifiedBadge,
        @Positive @Nullable Integer heightCm,
        @Nullable String weightDescription,
        @Nullable String cupDescription,
        @Nullable LocalDate publicVerifiedOn) {

    /**
     * @throws IllegalArgumentException 花名为空白或填报的年龄小于 18 岁
     */
    public ListingProfile {
        CatalogValues.required(stageName, "花名");
        Objects.requireNonNull(landmark, "地标");
        Objects.requireNonNull(profileSummary, "档案简介");
        Objects.requireNonNull(serviceDescription, "服务属性");
        if (heightCm != null && heightCm <= 0) {
            throw new IllegalArgumentException("身高必须为正数");
        }
        checkLabel(weightDescription, 80);
        checkLabel(cupDescription, 40);
        if (age != null && age < 18) {
            throw new IllegalArgumentException("档案主体必须年满 18 周岁");
        }
    }

    private static void checkLabel(@Nullable String value, int limit) {
        if (value != null && (value.isBlank() || value.codePointCount(0, value.length()) > limit)) {
            throw new IllegalArgumentException("展示属性为空白或超出长度限制");
        }
    }
}
