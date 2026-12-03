package com.studentunion.incentive.application.ranking.view;

import java.time.LocalDate;
import java.util.List;

import org.jspecify.annotations.Nullable;

/** 最新有数据的统计日及前十名，本人名次可以落在前十之外。 */
public record LeaderboardView(LocalDate statDate, List<LeaderboardEntry> entries, boolean telegramBound,
        @Nullable Integer myRankPosition, String updateFrequency) {

    /** 结果在本次读事务结束后仍保留同一个榜单快照。 */
    public LeaderboardView {
        entries = List.copyOf(entries);
    }
}
