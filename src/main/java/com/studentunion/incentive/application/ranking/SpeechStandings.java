package com.studentunion.incentive.application.ranking;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.shared.domain.PageQuery;
import com.studentunion.identity.PublicAuthorSummary;
import com.studentunion.identity.UserProfileLookup;
import com.studentunion.incentive.infrastructure.ranking.SpeechCount;
import com.studentunion.incentive.infrastructure.ranking.SpeechRank;
import com.studentunion.incentive.infrastructure.ranking.SpeechRankingStore;

/** 通过身份公开端口批量核验资格，实时排名与最终结算共用同一排序。 */
@Component
class SpeechStandings {

    private static final int PROFILE_BATCH = 500;
    private final SpeechRankingStore store;
    private final UserProfileLookup profiles;

    SpeechStandings(SpeechRankingStore store, UserProfileLookup profiles) {
        this.store = store;
        this.profiles = profiles;
    }

    /** 日结需要所有有效名次以持久化快照，返回的列表由结算事务独占。 */
    List<RankedSpeaker> live(LocalDate date) {
        return select(date, Integer.MAX_VALUE, null).leaders();
    }

    /**
     * 逐批核对有效身份，只保留前 limit 名及指定会员；拿到两者后即可结束。
     * member 非空时调用方已通过日期主键和身份查询确认本人有资格，避免因查找缺席者而遍历全日。
     */
    LiveRankSelection select(LocalDate date, int limit, @Nullable UUID member) {
        return scan(date, 0, limit, member, false);
    }

    /** 工作台需要精确人数；逐批核验到末尾，但只保留所请求的页面。 */
    LiveRankSelection page(LocalDate date, PageQuery page) {
        return scan(date, page.offset(), page.size(), null, true);
    }

    private LiveRankSelection scan(LocalDate date, long offset, int limit, @Nullable UUID member, boolean countAll) {
        List<RankedSpeaker> leaders = new ArrayList<>();
        @Nullable RankedSpeaker mine = null;
        @Nullable SpeechCount cursor = null;
        int eligible = 0;
        while (countAll || leaders.size() < limit || (member != null && mine == null)) {
            List<SpeechCount> batch = store.candidates(date, cursor, PROFILE_BATCH);
            if (batch.isEmpty()) {
                break;
            }
            Map<UUID, PublicAuthorSummary> authors = profiles.findPublicAuthors(batch.stream().map(SpeechCount::userId).toList());
            for (SpeechCount count : batch) {
                @Nullable PublicAuthorSummary author = authors.get(count.userId());
                if (author != null && author.telegramBound()) {
                    var speaker = new RankedSpeaker(author, ++eligible, count.messageCount());
                    if (eligible > offset && leaders.size() < limit) {
                        leaders.add(speaker);
                    }
                    if (count.userId().equals(member)) {
                        mine = speaker;
                    }
                }
            }
            if (batch.size() < PROFILE_BATCH) {
                break;
            }
            cursor = batch.getLast();
        }
        return new LiveRankSelection(leaders, mine, eligible);
    }

    /** 历史榜固定结算名次；停用或解绑后的账号不再公开展示，也不会触发重新排位。 */
    List<RankedSpeaker> visibleFinalists(List<SpeechRank> finalists) {
        Map<UUID, PublicAuthorSummary> authors = profiles.findPublicAuthors(finalists.stream().map(SpeechRank::userId).toList());
        List<RankedSpeaker> visible = new ArrayList<>();
        for (SpeechRank rank : finalists) {
            PublicAuthorSummary author = authors.get(rank.userId());
            if (author != null && author.telegramBound()) {
                visible.add(new RankedSpeaker(author, rank.rankPosition(), rank.messageCount()));
            }
        }
        return visible;
    }
}
