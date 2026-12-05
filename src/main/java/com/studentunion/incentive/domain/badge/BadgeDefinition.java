package com.studentunion.incentive.domain.badge;

/**
 * 当前启用的徽章规则，门槛及顺序来自规则字典。
 *
 * @param code 跨运营修订保持稳定的徽章编码
 * @param tierLevel 徽章在四级配置中的次序，一级为基础徽章
 * @param name 展示给会员的徽章名称
 * @param description 向会员说明该徽章含义的运营文案
 * @param requiredReputation 解锁该级徽章所需的最低整数信誉，首级为零，后续级别严格递增
 * @param iconKey 客户端定位该级徽章图标的资源键
 */
public record BadgeDefinition(
        String code,
        int tierLevel,
        String name,
        String description,
        long requiredReputation,
        String iconKey) {

    /** 将信誉值与本级门槛比较。积分冻结、扣除和返还均不影响徽章进度。 */
    public BadgeProgress progressAt(long reputationScore) {
        long remaining = Math.max(0, requiredReputation - reputationScore);
        return new BadgeProgress(code, tierLevel, name, description, requiredReputation, remaining, iconKey,
                remaining == 0);
    }
}
