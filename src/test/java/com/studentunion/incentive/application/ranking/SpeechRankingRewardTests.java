package com.studentunion.incentive.application.ranking;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("每日发言排行的实际奖励档位")
class SpeechRankingRewardTests {

    @ParameterizedTest
    @CsvSource({"1,100", "2,80", "3,65", "4,50", "10,50", "11,25", "50,25", "51,15", "100,15", "101,5"})
    @DisplayName("页面展示的含边界分档与入账金额一致")
    void reflectsActualRule(int rank, long expected) {
        var rules = new SpeechRankingProperties(null);

        assertThat(rules.pointsFor(rank)).isEqualTo(expected);
        assertThat(rules.tiers().stream().filter(t -> t.throughRank() == null || rank <= t.throughRank())
                .findFirst().orElseThrow().rewardPoints()).isEqualTo(expected);
    }
}
