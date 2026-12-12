package com.studentunion.incentive.application.ranking;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.application.IncentiveAudit;
import com.studentunion.incentive.application.ranking.view.AdminRankingDay;
import com.studentunion.incentive.application.ranking.view.RankingSettlement;
import com.studentunion.incentive.infrastructure.ranking.AdminRankingReader;
import com.studentunion.incentive.infrastructure.ranking.SpeechRankingStore;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.security.CurrentUserResolver;

/** 管理员读取实时或已结算日榜，并通过常规日结事务补发缺失奖励。 */
@Service
public class RankingAdminService {
    private final SpeechRankingService ranking;
    private final SpeechRankingStore store;
    private final AdminRankingReader reader;
    private final AdminAuditRecorder audit;
    private final CurrentUserResolver actors;
    private final Clock clock;

    RankingAdminService(SpeechRankingService ranking, SpeechRankingStore store, AdminRankingReader reader,
            AdminAuditRecorder audit, CurrentUserResolver actors, Clock clock) {
        this.ranking = ranking;
        this.store = store;
        this.reader = reader;
        this.audit = audit;
        this.actors = actors;
        this.clock = clock;
    }

    /** 榜单、人数与截止标记在同一数据库快照内读取。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminRankingDay day(LocalDate date, @Nullable String q, PageQuery page) {
        return reader.day(date, q, page);
    }

    /**
     * 定时与人工补结共享日期锁；仅首次真正完成的人工结算写入审计。
     * @throws ConflictException 该 UTC 日期尚未结束
     */
    @Transactional
    public RankingSettlement settle(LocalDate date) {
        return settle(date, null);
    }

    /**
     * 将调用方已核对的理由与首次人工日结提交，未收集理由的既有入口留空。
     * @throws ConflictException 该 UTC 日期尚未结束
     */
    @Transactional
    public RankingSettlement settle(LocalDate date, @Nullable String reason) {
        if (!date.isBefore(LocalDate.now(clock))) {
            throw new ConflictException("只能补结已结束的 UTC 自然日");
        }
        boolean completed = ranking.settleDailyRanking(date);
        int count = store.settledCount(date);
        if (completed) {
            audit.record(actors.resolve(), IncentiveAudit.RANKING_SETTLED, date.toString(), null, reason,
                    Map.of("statDate", date, "settledCount", count));
        }
        return new RankingSettlement(date, !completed, store.settledAt(date).orElseThrow(), count);
    }
}
