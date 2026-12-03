package com.studentunion.incentive.application.ranking;

import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 积分分档以名次上界为键，例如上界 3 对应上一档之后至第三名的奖励。 */
@ConfigurationProperties("app.incentive.ranking")
public class SpeechRankingProperties {

    private final NavigableMap<Integer, Long> rewards;

    /** 缺省奖励对应第一名、第二至三名和第四至十名，超出末档为零。 */
    public SpeechRankingProperties(@Nullable Map<Integer, Long> rewards) {
        this.rewards = new TreeMap<>(rewards == null ? Map.of(1, 100L, 3, 50L, 10, 20L) : rewards);
        if (this.rewards.entrySet().stream().anyMatch(tier -> tier.getKey() <= 0 || tier.getValue() < 0)) {
            throw new IllegalArgumentException("发言榜分档必须具有正名次和非负奖励");
        }
    }

    long pointsFor(int rank) {
        Map.Entry<Integer, Long> tier = rewards.ceilingEntry(rank);
        return tier == null ? 0 : tier.getValue();
    }
}
