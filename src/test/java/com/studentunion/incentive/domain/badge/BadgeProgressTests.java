package com.studentunion.incentive.domain.badge;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.studentunion.incentive.PointsStanding;
import com.studentunion.incentive.application.personal.IncentiveSummary;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("徽章页与个人汇总的信誉门槛")
class BadgeProgressTests {
    private static final List<Long> THRESHOLDS = List.of(0L, 5L, 50L, 100L);
    private static final List<BadgeDefinition> BADGES = IntStream.range(0, THRESHOLDS.size())
            .mapToObj(i -> new BadgeDefinition("B" + i, i + 1, "徽章", "信誉等级", THRESHOLDS.get(i), "icon"))
            .toList();

    @ParameterizedTest
    @CsvSource({"0,1,5", "4,1,1", "5,2,45", "49,2,1", "50,3,50", "99,3,1", "100,4,0", "150,4,0"})
    @DisplayName("余额中含大量积分时仍按信誉边界计算解锁数与下一级差额")
    void reputationThresholds(long reputation, int unlocked, long remaining) {
        List<BadgeProgress> badges = BADGES.stream().map(definition -> definition.progressAt(reputation)).toList();
        var balance = new PointsStanding(UUID.randomUUID(), 1500L, 500L, reputation);

        IncentiveSummary summary = IncentiveSummary.from(balance, badges);

        assertThat(summary.totalPoints()).isEqualTo(2000);
        assertThat(summary.totalBadgeCount()).isEqualTo(4);
        assertThat(summary.unlockedBadgeCount()).isEqualTo(unlocked);
        assertThat(summary.currentBadge()).isEqualTo(badges.get(unlocked - 1));
        assertThat(badges.stream().filter(BadgeProgress::unlocked)).hasSize(unlocked)
                .allMatch(badge -> badge.remainingReputation() == 0);
        if (unlocked < badges.size()) {
            assertThat(summary.nextBadge()).isEqualTo(badges.get(unlocked));
            assertThat(summary.nextBadge().remainingReputation()).isEqualTo(remaining);
        } else {
            assertThat(summary.nextBadge()).isNull();
        }
    }
}
