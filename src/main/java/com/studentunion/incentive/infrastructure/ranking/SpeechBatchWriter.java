package com.studentunion.incentive.infrastructure.ranking;

import java.sql.Timestamp;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;

import com.studentunion.incentive.domain.SpeechObservation;
import com.studentunion.shared.transfer.ImportWriteStrategy;

/** 两种写法使用相同的严格时间比较。调用方已持有日期锁，并按主键排序、压缩同批重复行。 */
@Repository
public class SpeechBatchWriter {
    private static final String INSERT = "INSERT INTO speech_daily_stat (stat_date, user_id, message_count, synced_at) ";
    static final String NEWER_ONLY = """
             ON CONFLICT (stat_date, user_id) DO UPDATE SET
                message_count = excluded.message_count, synced_at = excluded.synced_at, counter_source = NULL
             WHERE speech_daily_stat.synced_at < excluded.synced_at
            """;
    static final String UPSERT = INSERT + "VALUES (?, ?, ?, ?)" + NEWER_ONLY;
    private final JdbcTemplate jdbc;

    SpeechBatchWriter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 在调用方的同一事务内写入至多一个批次。空批次无需访问数据库。 */
    public void write(List<MemberSpeechSample> samples, ImportWriteStrategy strategy) {
        if (samples.isEmpty())
            return;
        if (strategy == ImportWriteStrategy.JDBC_BATCH) {
            jdbc.batchUpdate(UPSERT, samples.stream().map(sample -> {
                SpeechObservation value = sample.observation();
                return new Object[]{value.date(), sample.user(), value.count(), Timestamp.from(value.sampledAt())};
            }).toList());
        } else {
            jdbc.update(INSERT + """
                    SELECT * FROM unnest(?::date[], ?::uuid[], ?::integer[], ?::timestamptz[])
                    """ + NEWER_ONLY,
                    new SqlArrayValue("date", samples.stream().map(s -> s.observation().date()).toArray()),
                    new SqlArrayValue("uuid", samples.stream().map(MemberSpeechSample::user).toArray()),
                    new SqlArrayValue("int4", samples.stream().map(s -> s.observation().count()).toArray()),
                    new SqlArrayValue("timestamptz",
                            samples.stream().map(s -> s.observation().sampledAt().atOffset(ZoneOffset.UTC))
                                    .toArray()));
        }
    }
}
