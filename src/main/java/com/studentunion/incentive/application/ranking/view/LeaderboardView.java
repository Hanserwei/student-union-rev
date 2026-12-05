package com.studentunion.incentive.application.ranking.view;

import java.time.LocalDate;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * 最新有数据的统计日及前十名，本人名次可以落在前十之外。
 *
 * @param statDate 本榜实际展示的 UTC 自然日，今日尚无数据时可取最近的统计日
 * @param entries 前十名中当前可公开展示的会员成绩，按名次升序排列
 * @param telegramBound 本人当前是否绑定 Telegram，用于判断能否展示个人名次
 * @param myRankPosition 本人在所示统计日的名次，从一开始，未绑定或未参榜时为空
 * @param updateFrequency 说明发言数每小时同步、排名按 UTC 自然日结算的展示文案
 */
public record LeaderboardView(
        LocalDate statDate,
        List<LeaderboardEntry> entries,
        boolean telegramBound,
        @Nullable Integer myRankPosition,
        String updateFrequency) {

    /** 结果在本次读事务结束后仍保留同一个榜单快照。 */
    public LeaderboardView {
        entries = List.copyOf(entries);
    }
}
