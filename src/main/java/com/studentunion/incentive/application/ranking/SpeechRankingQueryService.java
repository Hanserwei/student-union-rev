package com.studentunion.incentive.application.ranking;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.identity.PublicAuthorSummary;
import com.studentunion.identity.UserProfileLookup;
import com.studentunion.incentive.application.ranking.view.DailyRankingView;
import com.studentunion.incentive.application.ranking.view.LeaderboardView;
import com.studentunion.incentive.infrastructure.ranking.SpeechRank;
import com.studentunion.incentive.infrastructure.ranking.SpeechRankingStore;

/** 从同一个数据库快照读取会员的七日成绩和登录后可见的发言榜。 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class SpeechRankingQueryService {

    private static final String FREQUENCY = "发言数每小时同步，按 UTC 自然日结算";
    private final SpeechRankingStore store;
    private final SpeechStandings standings;
    private final UserProfileLookup profiles;
    private final Clock clock;

    SpeechRankingQueryService(SpeechRankingStore store, SpeechStandings standings, UserProfileLookup profiles,
            Clock clock) {
        this.store = store;
        this.standings = standings;
        this.profiles = profiles;
        this.clock = clock;
    }

    /** 总是返回从今天起倒序的七天，缺席日名次为空，当天仅显示实时发言数。 */
    public List<DailyRankingView> weekly(UUID userId) {
        LocalDate today = LocalDate.now(clock);
        Map<LocalDate, SpeechRank> history = store.history(userId, today.minusDays(6), today).stream()
                .collect(Collectors.toMap(SpeechRank::statDate, Function.identity()));
        RankedSpeaker current = store.hasStat(today, userId) && bound(userId)
                ? standings.select(today, 0, userId).member()
                : null;
        List<DailyRankingView> week = new ArrayList<>();
        week.add(new DailyRankingView(today, current == null ? null : current.rankPosition(),
                current == null ? 0 : current.messageCount(), 0, "UNSETTLED"));
        Map<LocalDate, Integer> sampled = store.sampledCounts(userId, today.minusDays(6), today);
        Set<LocalDate> closed = store.closedDays(today.minusDays(6), today);
        for (int age = 1; age <= 6; age++) {
            LocalDate date = today.minusDays(age);
            SpeechRank rank = history.get(date);
            if (closed.contains(date)) {
                week.add(new DailyRankingView(date, rank == null ? null : rank.rankPosition(),
                        rank == null ? 0 : rank.messageCount(), rank == null ? 0 : rank.rewardPoints(), "SETTLED"));
            } else {
                week.add(new DailyRankingView(date, null, sampled.getOrDefault(date, 0), 0, "UNSETTLED"));
            }
        }
        return List.copyOf(week);
    }

    /** 优先展示今日，有效统计尚未到达时回退至最近榜单，本人名次与展示日期相同。 */
    public LeaderboardView leaderboard(UUID userId) {
        LocalDate today = LocalDate.now(clock);
        LocalDate date = store.latestOnOrBefore(today).orElse(today);
        boolean bound = bound(userId);
        if (store.isClosed(date)) {
            List<RankedSpeaker> top = standings.visibleFinalists(store.topTen(date));
            Integer rank = bound
                    ? store.history(userId, date, date.plusDays(1)).stream()
                            .findFirst().map(SpeechRank::rankPosition).orElse(null)
                    : null;
            return new LeaderboardView(date, top.stream().map(RankedSpeaker::display).toList(), bound, rank, FREQUENCY);
        }

        UUID participatingMember = bound && store.hasStat(date, userId) ? userId : null;
        LiveRankSelection ranks = standings.select(date, 10, participatingMember);
        return new LeaderboardView(date, ranks.leaders().stream().map(RankedSpeaker::display).toList(),
                bound, ranks.member() == null ? null : ranks.member().rankPosition(), FREQUENCY);
    }

    private boolean bound(UUID userId) {
        return profiles.findPublicAuthor(userId).map(PublicAuthorSummary::telegramBound).orElse(false);
    }
}
