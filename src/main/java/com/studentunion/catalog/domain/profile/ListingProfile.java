package com.studentunion.catalog.domain.profile;

import java.util.Objects;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.CatalogValues;

/** 一次核验覆盖的公开资料快照。年龄可在草稿中暂缺，负面核验和年龄未知都不能通过发布守卫。 */
public record ListingProfile(String stageName, String landmark, String profileSummary, @Nullable Integer age,
        String serviceDescription, boolean verifiedBadge) {

    /**
     * @throws IllegalArgumentException 花名为空白或填报的年龄小于 18 岁
     */
    public ListingProfile {
        CatalogValues.required(stageName, "花名");
        Objects.requireNonNull(landmark, "地标");
        Objects.requireNonNull(profileSummary, "档案简介");
        Objects.requireNonNull(serviceDescription, "服务属性");
        if (age != null && age < 18) {
            throw new IllegalArgumentException("档案主体必须年满 18 周岁");
        }
    }
}
