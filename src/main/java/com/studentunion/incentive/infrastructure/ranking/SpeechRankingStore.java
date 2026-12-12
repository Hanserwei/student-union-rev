package com.studentunion.incentive.infrastructure.ranking;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;

import com.studentunion.incentive.api.SpeechSyncResult;
import com.studentunion.incentive.domain.SpeechObservation;

/** 持久化发言榜的日快照；调用方须在同一事务中持有日期锁直至结算完成。 */
@Repository
public class SpeechRankingStore {

    private final JdbcClient jdbc;

    SpeechRankingStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 同日同步可以并行。行上的采样时间控制覆盖顺序，日期共享锁阻止与结算交错。 */
    public void lockForSync(LocalDate date) {
        jdbc.sql("SELECT pg_advisory_xact_lock_shared(19544, CAST(:day AS integer))")
                .param("day", Math.toIntExact(date.toEpochDay())).query((rs, row) -> true).single();
    }

    /** 批量同步按日期升序获取同一组共享锁，随后用新语句快照识别已经完成日结的日期。 */
    public Set<LocalDate> lockAndFindClosed(Collection<LocalDate> dates) {
        jdbc.sql("""
                SELECT pg_advisory_xact_lock_shared(19544, day - DATE '1970-01-01')
                FROM (SELECT unnest(CAST(? AS date[])) AS day ORDER BY day) ordered
                """).param(new SqlArrayValue("date", dates.toArray())).query((rs, n) -> true).list();
        return Set.copyOf(jdbc.sql("SELECT stat_date FROM speech_settlement_day WHERE stat_date IN (:dates)")
                .param("dates", dates).query(LocalDate.class).list());
    }

    /** 结算获取同一日期的排他事务锁，空榜及尚无统计行的日期也受保护。 */
    public void lockDay(LocalDate date) {
        jdbc.sql("SELECT pg_advisory_xact_lock(19544, CAST(:day AS integer))")
                .param("day", Math.toIntExact(date.toEpochDay())).query((rs, row) -> true).single();
    }

    /** 完成标记与所有积分流水一起提交，已完成的日期可安全跳过。 */
    public boolean isClosed(LocalDate date) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM speech_settlement_day WHERE stat_date=?)")
                .param(date).query(Boolean.class).single();
    }

    /** 按一个 SQL 快照取窗口内确已完成的结算日，空榜也可以已结算。 */
    public Set<LocalDate> closedDays(LocalDate start, LocalDate endExclusive) {
        return Set.copyOf(jdbc.sql("SELECT stat_date FROM speech_settlement_day WHERE stat_date >= ? AND stat_date < ?")
                .params(start, endExclusive).query(LocalDate.class).list());
    }

    /** 未完成日结时仍可展示已采集发言数，不提前发放或估算奖励。 */
    public Map<LocalDate, Integer> sampledCounts(UUID owner, LocalDate start, LocalDate endExclusive) {
        return jdbc.sql(
                "SELECT stat_date,message_count FROM speech_daily_stat WHERE user_id=? AND stat_date>=? AND stat_date<?")
                .params(owner, start, endExclusive).query(rs -> {
                    Map<LocalDate, Integer> counts = new HashMap<>();
                    while (rs.next()) {
                        counts.put(rs.getObject("stat_date", LocalDate.class), rs.getInt("message_count"));
                    }
                    return counts;
                });
    }

    /** 小时数据是来源系统的日累计快照，迟到或重复的旧快照不能覆盖新值。 */
    public void sync(LocalDate date, UUID user, int count, Instant sampledAt) {
        jdbc.sql(SpeechBatchWriter.UPSERT).param(date).param(user).param(count).param(Timestamp.from(sampledAt))
                .update();
    }

    /** 组合主键可直接判断本人是否有采样；缺席的会员无需扫描当日排名。 */
    public boolean hasStat(LocalDate date, UUID user) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM speech_daily_stat WHERE stat_date=? AND user_id=?)")
                .params(date, user).query(Boolean.class).single();
    }

    /**
     * 按发言数降序、UUID 升序取下一批。两段互斥范围分别在排序索引上定位，
     * 同分人数很多时也无需用 OFFSET 重新扫描上一批。
     */
    public List<SpeechCount> candidates(LocalDate date, @Nullable SpeechCount after, int limit) {
        if (after == null) {
            return jdbc.sql("""
                    SELECT user_id, message_count FROM speech_daily_stat WHERE stat_date = ? AND message_count > 0
                    ORDER BY message_count DESC, user_id LIMIT ?
                    """).params(date, limit).query(SpeechCount.class).list();
        }
        return jdbc.sql("""
                (SELECT user_id, message_count FROM speech_daily_stat
                 WHERE stat_date = :day AND message_count = :count AND user_id > :user
                 ORDER BY user_id LIMIT :limit)
                UNION ALL
                (SELECT user_id, message_count FROM speech_daily_stat
                 WHERE stat_date = :day AND message_count > 0 AND message_count < :count
                 ORDER BY message_count DESC, user_id LIMIT :limit)
                ORDER BY message_count DESC, user_id LIMIT :limit
                """).param("day", date).param("count", after.messageCount()).param("user", after.userId())
                .param("limit", limit).query(SpeechCount.class).list();
    }

    /** 联调数据或上游快照可以保留未结算行。正式结算时仅保留当时有资格的会员。 */
    public void clearProvisionalRanks(LocalDate date) {
        jdbc.sql("DELETE FROM speech_daily_ranking WHERE stat_date=? AND settlement_status='UNSETTLED'")
                .param(date).update();
    }

    /** 写入正式榜单，包括积分为零的榜外名次。 */
    public void record(SpeechRank rank, Instant now) {
        jdbc.sql("""
                INSERT INTO speech_daily_ranking
                    (stat_date, user_id, rank_position, message_count, reward_points, settlement_status, settled_at)
                VALUES (?, ?, ?, ?, ?, 'SETTLED', ?)
                """).param(rank.statDate()).param(rank.userId()).param(rank.rankPosition())
                .param(rank.messageCount()).param(rank.rewardPoints()).param(Timestamp.from(now)).update();
    }

    /** 空榜也须落完成标记，否则后来补到的统计可能重开已结算日期。 */
    public void close(LocalDate date, Instant now) {
        jdbc.sql("INSERT INTO speech_settlement_day(stat_date, settled_at) VALUES (?, ?)")
                .param(date).param(Timestamp.from(now)).update();
    }

    /** 恢复定时任务时可补结停机期间已收集数据的日期。 */
    public List<LocalDate> outstandingBefore(LocalDate today) {
        return jdbc.sql("""
                SELECT DISTINCT s.stat_date FROM speech_daily_stat s WHERE s.stat_date < ?
                AND NOT EXISTS (SELECT 1 FROM speech_settlement_day d WHERE d.stat_date=s.stat_date)
                ORDER BY s.stat_date
                """).param(today).query(LocalDate.class).list();
    }

    /** 没有当天数据时大厅展示最近一个有统计的日期。 */
    public Optional<LocalDate> latestOnOrBefore(LocalDate today) {
        return jdbc.sql("SELECT stat_date FROM speech_daily_stat WHERE stat_date <= ? ORDER BY stat_date DESC LIMIT 1")
                .param(today).query(LocalDate.class).optional();
    }

    /** 读取指定日期的前十名，积分与结算时保存的快照保持一致。 */
    public List<SpeechRank> topTen(LocalDate date) {
        return jdbc.sql("""
                SELECT stat_date, user_id, rank_position, message_count, reward_points FROM speech_daily_ranking
                WHERE stat_date=? AND settlement_status='SETTLED' ORDER BY rank_position LIMIT 10
                """).param(date).query(SpeechRank.class).list();
    }

    /** 本人的历史成绩从已结算快照读取，个人窗口之外的数据由数据库过滤。 */
    public List<SpeechRank> history(UUID user, LocalDate start, LocalDate today) {
        return jdbc.sql("""
                SELECT stat_date, user_id, rank_position, message_count, reward_points FROM speech_daily_ranking
                WHERE user_id=? AND stat_date >= ? AND stat_date < ? AND settlement_status='SETTLED'
                ORDER BY stat_date DESC
                """).param(user).param(start).param(today).query(SpeechRank.class).list();
    }

    /** 返回和整日奖励共同提交的完成时间，尚未结算时为空。 */
    public Optional<Instant> settledAt(LocalDate date) {
        return jdbc.sql("SELECT settled_at FROM speech_settlement_day WHERE stat_date=?")
                .param(date).query((rs, i) -> rs.getTimestamp(1).toInstant()).optional();
    }

    /** 完成日的参榜人数来自冻结的成绩，后续会员解绑不影响历史总数。 */
    public int settledCount(LocalDate date) {
        return jdbc.sql("SELECT count(*) FROM speech_daily_ranking WHERE stat_date=? AND settlement_status='SETTLED'")
                .param(date).query(Integer.class).single();
    }

    /**
     * 同来源按累计条数判新，反序提交不会推进最后发言时间。人工导入仍按原有严格时间顺序参与竞争。
     * 未更新时 UPSERT 已持有冲突行锁，可以据当前来源可靠区分覆盖和跳过。
     */
    public SpeechSyncResult syncCounter(UUID user, long telegramId, SpeechObservation sample) {
        int changed = jdbc.sql("""
                INSERT INTO speech_daily_stat AS s (stat_date, user_id, message_count, synced_at, counter_source)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (stat_date, user_id) DO UPDATE SET
                    message_count = excluded.message_count, synced_at = excluded.synced_at,
                    counter_source = excluded.counter_source
                WHERE CASE WHEN s.counter_source = excluded.counter_source
                    THEN s.message_count < excluded.message_count
                    ELSE s.synced_at < excluded.synced_at END
                """).params(sample.date(), user, sample.count(), Timestamp.from(sample.sampledAt()), telegramId)
                .update();
        if (changed == 1) {
            return SpeechSyncResult.APPLIED;
        }
        boolean covered = jdbc.sql("""
                SELECT counter_source IS NOT DISTINCT FROM ? AND message_count >= ?
                FROM speech_daily_stat WHERE stat_date = ? AND user_id = ?
                """).params(telegramId, sample.count(), sample.date(), user).query(Boolean.class).single();
        return covered ? SpeechSyncResult.COVERED : SpeechSyncResult.SUPERSEDED;
    }
}
