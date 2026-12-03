package com.studentunion.incentive.domain.badge;

/** 个人汇总与徽章页共用的单级徽章投影，达到门槛时剩余信誉为零。 */
public record BadgeProgress(String code, int tierLevel, String name, String description,
        long requiredReputation, long remainingReputation, String iconKey, boolean unlocked) {}
