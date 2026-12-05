package com.studentunion.incentive.domain.badge;

/**
 * 个人汇总与徽章页共用的单级徽章投影，达到门槛时剩余信誉为零。
 *
 * @param code 跨运营修订保持稳定的徽章编码
 * @param tierLevel 徽章在四级配置中的次序，一级为基础徽章
 * @param name 展示给会员的徽章名称
 * @param description 向会员说明该徽章含义的运营文案
 * @param requiredReputation 解锁该级徽章所需的最低整数信誉，首级为零，后续级别严格递增
 * @param remainingReputation 以当前信誉达到门槛尚缺的整数信誉值，已解锁时为零
 * @param iconKey 客户端定位该级徽章图标的资源键
 * @param unlocked 本人的当前信誉是否已达到该级徽章门槛
 */
public record BadgeProgress(
        String code,
        int tierLevel,
        String name,
        String description,
        long requiredReputation,
        long remainingReputation,
        String iconKey,
        boolean unlocked) {}
