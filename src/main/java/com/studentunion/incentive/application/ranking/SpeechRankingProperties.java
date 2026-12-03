package com.studentunion.incentive.application.ranking;

import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

import com.studentunion.incentive.application.ranking.view.RankingRewardTier;

/** 积分分档以名次上界为键，例如上界 3 对应上一档之后至第三名的奖励。 */
@ConfigurationProperties("app.incentive.ranking")
public class SpeechRankingProperties {

    private static final Map<Integer, Long> DEFAULT_REWARDS = Map.of(
            1, 100L, 2, 80L, 3, 65L, 10, 50L, 50, 25L, 100, 15L, Integer.MAX_VALUE, 5L);
    private final NavigableMap<Integer, Long> rewards;

    /** 配置键为包含的名次上界；最后一档可覆盖所有后续名次。 */
    public SpeechRankingProperties(@Nullable Map<Integer, Long> rewards) {
        this.rewards = new TreeMap<>(rewards == null ? DEFAULT_REWARDS : rewards);
        if (this.rewards.entrySet().stream().anyMatch(tier -> tier.getKey() <= 0 || tier.getValue() < 0)) {
            throw new IllegalArgumentException("发言榜分档必须具有正名次和非负奖励");
        }
    }

    /** 提供与日结相同的升序分档，末档无上限时使用空上界。 */
    public List<RankingRewardTier> tiers() {
        return rewards.entrySet().stream().map(entry -> new RankingRewardTier(
                entry.getKey() == Integer.MAX_VALUE ? null : entry.getKey(), entry.getValue())).toList();
    }

    long pointsFor(int rank) {
        Map.Entry<Integer, Long> tier = rewards.ceilingEntry(rank);
        return tier == null ? 0 : tier.getValue();
    }
}
