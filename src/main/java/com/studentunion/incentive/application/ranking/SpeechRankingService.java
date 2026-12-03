package com.studentunion.incentive.application.ranking;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.identity.PublicAuthorSummary;
import com.studentunion.identity.UserProfileLookup;
import com.studentunion.incentive.application.reward.IncentiveRewards;
import com.studentunion.incentive.infrastructure.ranking.SpeechRank;
import com.studentunion.incentive.infrastructure.ranking.SpeechRankingStore;
import com.studentunion.shared.error.BusinessException;

/** 接收可信来源的小时累计数，以 UTC 自然日冻结名次并在同一事务发奖。 */
@Service
public class SpeechRankingService {

    private final SpeechRankingStore store;
    private final SpeechStandings standings;
    private final UserProfileLookup profiles;
    private final IncentiveRewards rewards;
    private final SpeechRankingProperties rules;
    private final Clock clock;

    SpeechRankingService(SpeechRankingStore store, SpeechStandings standings, UserProfileLookup profiles,
            IncentiveRewards rewards, SpeechRankingProperties rules, Clock clock) {
        this.store = store;
        this.standings = standings;
        this.profiles = profiles;
        this.rewards = rewards;
        this.rules = rules;
        this.clock = clock;
    }

    /**
     * 用采样时间判定同日小时快照的新旧。跳过已结算日和未绑定的会员。
     * @throws BusinessException 发言数为负、采样早于统计日或采样时刻尚未到达
     */
    @Transactional
    public void syncHourly(LocalDate statDate, UUID userId, int messageCount, Instant sampledAt) {
        if (messageCount < 0 || sampledAt.isBefore(statDate.atStartOfDay(ZoneOffset.UTC).toInstant())
                || sampledAt.isAfter(clock.instant())) {
            throw new BusinessException("发言统计须使用非负的累计数和已经到达的统计时间");
        }
        store.lockForSync(statDate);
        if (!store.isClosed(statDate) && profiles.findPublicAuthor(userId).filter(PublicAuthorSummary::telegramBound).isPresent()) {
            store.sync(statDate, userId, messageCount, sampledAt);
        }
    }

    /**
     * 固化已经结束的 UTC 日期。日期锁覆盖重跑与最后一次统计同步，事务回滚允许整日重试。
     * @return 仅首次成功结算返回 true，重跑沿用既有回执
     * @throws BusinessException 统计日期尚未结束
     */
    @Transactional
    public boolean settleDailyRanking(LocalDate statDate) {
        if (!statDate.isBefore(LocalDate.now(clock))) {
            throw new BusinessException("只能结算已结束的 UTC 统计日");
        }
        store.lockDay(statDate);
        if (store.isClosed(statDate)) {
            return false;
        }
        store.clearProvisionalRanks(statDate);
        Instant now = clock.instant();
        List<RankedSpeaker> ranked = standings.live(statDate);
        // 不同日期、竞拍场次可能涉及同一组账号。入账按 PostgreSQL 的 UUID 顺序加锁，名次保持原值。
        ranked.sort(Comparator.comparing(speaker -> speaker.author().userId().toString()));
        for (RankedSpeaker speaker : ranked) {
            UUID user = speaker.author().userId();
            long points = rules.pointsFor(speaker.rankPosition());
            if (points > 0) {
                rewards.grantSpeechRanking(user, statDate, points);
            }
            store.record(new SpeechRank(statDate, user, speaker.rankPosition(), speaker.messageCount(), points), now);
        }
        store.close(statDate, now);
        return true;
    }
}
