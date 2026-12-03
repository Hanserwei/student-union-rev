package com.studentunion.incentive.domain.badge;

/** 当前启用的徽章规则，门槛及顺序来自规则字典。 */
public record BadgeDefinition(String code, int tierLevel, String name, String description,
        long requiredReputation, String iconKey) {

    /** 将信誉值与本级门槛比较。积分冻结、扣除和返还均不影响徽章进度。 */
    public BadgeProgress progressAt(long reputationScore) {
        long remaining = Math.max(0, requiredReputation - reputationScore);
        return new BadgeProgress(code, tierLevel, name, description, requiredReputation, remaining, iconKey,
                remaining == 0);
    }
}
