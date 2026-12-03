package com.studentunion.incentive.application.ranking;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.studentunion.incentive.infrastructure.ranking.SpeechRankingStore;

/** UTC 跨日后补结尚未完成的日期，各日独立提交，重启不会重复发奖。 */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "app.incentive.ranking.scheduler-enabled", havingValue = "true")
class SpeechRankingScheduler {

    private static final Logger LOG = LoggerFactory.getLogger(SpeechRankingScheduler.class);
    private final Clock clock;
    private final SpeechRankingStore store;
    private final SpeechRankingService service;

    SpeechRankingScheduler(Clock clock, SpeechRankingStore store, SpeechRankingService service) {
        this.clock = clock;
        this.store = store;
        this.service = service;
    }

    @Scheduled(cron = "0 5 0 * * *", zone = "UTC")
    void settlePastDays() {
        LocalDate today = LocalDate.now(clock);
        Set<LocalDate> outstanding = new LinkedHashSet<>(store.outstandingBefore(today));
        outstanding.add(today.minusDays(1));
        for (LocalDate date : outstanding) {
            try {
                service.settleDailyRanking(date);
            } catch (RuntimeException failure) {
                // 保留失败日期供下一轮补结，其他统计日仍能独立到账。
                LOG.error("发言榜 {} 结算失败，下一轮重试", date, failure);
            }
        }
    }
}
