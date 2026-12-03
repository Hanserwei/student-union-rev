package com.studentunion.incentive.application.personal;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.PointsStanding;
import com.studentunion.incentive.domain.badge.BadgeProgress;

/** 会员可支配与已冻结积分、信誉余额，以及当前和下一枚徽章。 */
public record IncentiveSummary(long availablePoints, long frozenPoints, long totalPoints, long reputationScore,
        int unlockedBadgeCount, int totalBadgeCount, @Nullable BadgeProgress currentBadge,
        @Nullable BadgeProgress nextBadge) {

    /** 从同一账户快照与按等级递增的徽章列表生成头部展示，满级时下一枚为空。 */
    public static IncentiveSummary from(PointsStanding balance, List<BadgeProgress> badges) {
        List<BadgeProgress> unlocked = badges.stream().filter(BadgeProgress::unlocked).toList();
        return new IncentiveSummary(balance.availablePoints(), balance.frozenPoints(),
                Math.addExact(balance.availablePoints(), balance.frozenPoints()), balance.reputationScore(),
                unlocked.size(), badges.size(), unlocked.isEmpty() ? null : unlocked.getLast(),
                badges.stream().filter(badge -> !badge.unlocked()).findFirst().orElse(null));
    }
}
