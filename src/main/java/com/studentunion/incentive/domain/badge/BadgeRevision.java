package com.studentunion.incentive.domain.badge;

/**
 * 运营人员为同一级别徽章提交的展示资料和信誉门槛。
 *
 * @param name 向会员展示的徽章名称
 * @param description 徽章含义及解锁条件的说明
 * @param threshold 解锁所需的最低信誉值
 * @param iconKey 徽章图标的字典键
 * @param enabled 该级别是否在会员端启用
 */
public record BadgeRevision(
        String name,
        String description,
        long threshold,
        String iconKey,
        boolean enabled) {}
