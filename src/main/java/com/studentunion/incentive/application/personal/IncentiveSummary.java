package com.studentunion.incentive.application.personal;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.PointsStanding;
import com.studentunion.incentive.domain.badge.BadgeProgress;

/**
 * 会员可支配与已冻结积分、信誉余额，以及当前和下一枚徽章。
 *
 * @param availablePoints 当前可支配的非负整数积分，已冻结的担保单独记账
 * @param frozenPoints 当前仍用作竞拍担保的非负整数积分
 * @param totalPoints 同一账户快照中可用积分与冻结积分之和，单位为整数积分
 * @param reputationScore 账户当前的非负整数信誉值，用于判定徽章与竞拍资格
 * @param unlockedBadgeCount 当前已启用徽章中，本人达到信誉门槛的数量
 * @param totalBadgeCount 当前对会员开放的徽章级别数量
 * @param currentBadge 本人已解锁的最高启用徽章，未解锁任何启用级别时为空
 * @param nextBadge 当前信誉尚未达到的最低启用徽章，已解锁全部启用级别时为空
 */
public record IncentiveSummary(
        long availablePoints,
        long frozenPoints,
        long totalPoints,
        long reputationScore,
        int unlockedBadgeCount,
        int totalBadgeCount,
        @Nullable BadgeProgress currentBadge,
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
