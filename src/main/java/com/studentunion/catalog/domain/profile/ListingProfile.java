package com.studentunion.catalog.domain.profile;

import java.time.LocalDate;
import java.util.Objects;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.CatalogValues;

/** 一次核验覆盖的公开资料快照。年龄可在草稿中暂缺，负面核验和年龄未知都不能通过发布守卫。 */
public record ListingProfile(@NotBlank String stageName, @NotNull String landmark, @NotNull String profileSummary,
        @Min(18) @Nullable Integer age, @NotNull String serviceDescription, boolean verifiedBadge,
        @Positive @Nullable Integer heightCm, @Nullable String weightDescription, @Nullable String cupDescription,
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
