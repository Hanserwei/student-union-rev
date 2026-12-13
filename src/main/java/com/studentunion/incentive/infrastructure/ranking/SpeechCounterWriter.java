package com.studentunion.incentive.infrastructure.ranking;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;

import com.studentunion.incentive.api.SpeechCounterSample;
import com.studentunion.incentive.api.SpeechSyncResult;
import com.studentunion.incentive.domain.SpeechObservation;

/** 在日期事务锁内维护采集来源归属。移除旧归属与写入新快照共用事务，人工采样始终按严格时间顺序竞争。 */
@Repository
public class SpeechCounterWriter {
    private static final String INSERT = """
            INSERT INTO speech_daily_stat AS s (stat_date, user_id, message_count, synced_at, counter_source)
            """;
    private static final String UPSERT = """
             ON CONFLICT (stat_date, user_id) DO UPDATE SET
                message_count = excluded.message_count, synced_at = excluded.synced_at,
                counter_source = excluded.counter_source
             WHERE CASE WHEN s.counter_source = excluded.counter_source
                THEN s.message_count < excluded.message_count
                ELSE s.synced_at < excluded.synced_at END
            """;

    private final JdbcClient jdbc;

    SpeechCounterWriter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 同日不同来源可以并行，同一来源先串行再查绑定，避免两次认领各自写入不同账号。 */
    public void lockSource(LocalDate day, long source) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended('speech-source:' || CAST(? AS text), ?))")
                .params(source, day.toEpochDay()).query((rs, row) -> true).single();
    }

    /**
     * 小时同步按来源迁移旧快照。较晚提交的旧读数即使遇到换绑，也不能把同来源的累计数调低。
     * @return 只有写入或相同来源已覆盖时，采集器才可以推进确认进度
     */
    public SpeechSyncResult sync(@Nullable UUID owner, long source, SpeechObservation sample) {
        SpeechObservation previous = jdbc.sql("""
                DELETE FROM speech_daily_stat
                WHERE stat_date = ? AND counter_source = ? AND NOT legacy_counter_duplicate
                    AND user_id IS DISTINCT FROM ?
                RETURNING message_count, synced_at
                """).params(sample.date(), source, owner)
                .query((rs, row) -> new SpeechObservation(sample.date(), rs.getInt("message_count"),
                        rs.getTimestamp("synced_at").toInstant()))
                .optional().orElse(null);
        if (owner == null) {
            return SpeechSyncResult.UNBOUND;
        }
        SpeechObservation latest = previous != null && previous.count() >= sample.count() ? previous : sample;
        int changed = jdbc.sql(INSERT + " VALUES (?, ?, ?, ?, ?)" + UPSERT)
                .params(latest.date(), owner, latest.count(), Timestamp.from(latest.sampledAt()), source).update();
        if (changed == 1) {
            return SpeechSyncResult.APPLIED;
        }
        boolean covered = jdbc.sql("""
                SELECT counter_source IS NOT DISTINCT FROM ? AND message_count >= ?
                FROM speech_daily_stat WHERE stat_date = ? AND user_id = ?
                """).params(source, sample.count(), sample.date(), owner).query(Boolean.class).single();
        return covered ? SpeechSyncResult.COVERED : SpeechSyncResult.SUPERSEDED;
    }

    /**
     * 日结已持有日期排他锁和本页有效绑定的共享锁。先移除失效的两端，防止互换账号、跨页迁移时
     * 旧来源按更晚的时间挡住当前来源。人工数据不参与移除，仍使用小时同步的覆盖规则。
     * @return 实际写入或已被同一来源更高计数覆盖的标识集合
     */
    public Set<Long> reconcile(LocalDate day, List<SpeechCounterSample> samples, Map<Long, UUID> owners) {
        Object[] sources = samples.stream().map(SpeechCounterSample::telegramUserId).toArray();
        List<@Nullable UUID> users = samples.stream().map(sample -> owners.get(sample.telegramUserId())).toList();
        jdbc.sql("""
                DELETE FROM speech_daily_stat s
                USING unnest(?::bigint[], ?::uuid[]) AS current_owner(source, member)
                WHERE s.stat_date = ? AND s.counter_source IS NOT NULL AND NOT s.legacy_counter_duplicate
                  AND ((s.counter_source = current_owner.source AND s.user_id IS DISTINCT FROM current_owner.member)
                    OR (s.user_id = current_owner.member AND s.counter_source <> current_owner.source))
                """).params(new SqlArrayValue("int8", sources), new SqlArrayValue("uuid", users.toArray()), day)
                .update();
        if (owners.isEmpty()) {
            return Set.of();
        }
        jdbc.sql(INSERT + """
                SELECT ?, member, messages, sampled, source
                FROM unnest(?::bigint[], ?::uuid[], ?::int[], ?::timestamptz[])
                    AS input(source, member, messages, sampled)
                WHERE member IS NOT NULL
                """ + UPSERT)
                .params(day, new SqlArrayValue("int8", sources), new SqlArrayValue("uuid", users.toArray()),
                        new SqlArrayValue("int4", samples.stream().map(SpeechCounterSample::messageCount).toArray()),
                        new SqlArrayValue("timestamptz", samples.stream()
                                .map(sample -> sample.sampledAt().atOffset(ZoneOffset.UTC)).toArray()))
                .update();
        return Set.copyOf(jdbc.sql("""
                SELECT counter_source FROM speech_daily_stat
                WHERE stat_date = ? AND counter_source = ANY(?::bigint[]) AND NOT legacy_counter_duplicate
                """).params(day, new SqlArrayValue("int8", sources)).query(Long.class).list());
    }
}
