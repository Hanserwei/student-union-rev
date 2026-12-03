package com.studentunion.incentive.application.ranking;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.identity.PublicAuthorSummary;
import com.studentunion.identity.UserProfileLookup;
import com.studentunion.incentive.application.ranking.view.DailyRankingView;
import com.studentunion.incentive.application.ranking.view.LeaderboardView;
import com.studentunion.incentive.infrastructure.ranking.SpeechCount;
import com.studentunion.incentive.infrastructure.ranking.SpeechRankingStore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("发言榜读取的扫描范围")
class SpeechRankingReadTests {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-02-03T10:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate DATE = LocalDate.now(CLOCK);
    private final SpeechRankingStore store = mock(SpeechRankingStore.class);
    private final UserProfileLookup profiles = mock(UserProfileLookup.class);
    private final SpeechRankingQueryService queries = new SpeechRankingQueryService(store,
            new SpeechStandings(store, profiles), profiles, CLOCK);
    private final UUID owner = UUID.randomUUID();

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("无当日统计或有统计但未绑定的会员，查看周榜均不扫描全榜")
    void weeklySkipsAbsentOrUnbound(boolean hasStat) {
        when(store.hasStat(DATE, owner)).thenReturn(hasStat);
        when(profiles.findPublicAuthor(owner)).thenReturn(Optional.of(
                new PublicAuthorSummary(owner, "会员", null, !hasStat)));

        List<DailyRankingView> week = queries.weekly(owner);

        assertThat(week).hasSize(7);
        assertThat(week.getFirst()).isEqualTo(new DailyRankingView(DATE, null, 0, 0, "UNSETTLED"));
        verify(store, never()).candidates(any(), isNull(), anyInt());
        verify(profiles, never()).findPublicAuthors(any());
    }

    @Test
    @DisplayName("无本人名次时拿到前十名即结束，即使首批候选已满")
    void stopsAtTopTen() {
        // 这一页填满查询实际指定的批量上限。禁止通过一页不足上限凑巧结束。
        when(store.candidates(eq(DATE), isNull(), anyInt())).thenAnswer(call -> {
            int limit = call.getArgument(2);
            return IntStream.rangeClosed(1, limit).mapToObj(n -> new SpeechCount(new UUID(0, n), 20)).toList();
        });
        when(profiles.findPublicAuthors(any())).thenAnswer(call -> {
            List<UUID> ids = call.getArgument(0);
            return ids.stream().collect(Collectors.toMap(Function.identity(),
                    id -> new PublicAuthorSummary(id, "参赛会员", null, true)));
        });

        LeaderboardView result = queries.leaderboard(owner);

        assertThat(result.entries()).hasSize(10);
        assertThat(result.myRankPosition()).isNull();
        verify(store, times(1)).candidates(eq(DATE), isNull(), anyInt());
        verify(store, never()).candidates(eq(DATE), any(SpeechCount.class), anyInt());
        verify(profiles).findPublicAuthor(owner);
        verify(profiles).findPublicAuthors(any());
        verifyNoMoreInteractions(profiles);
    }
}
