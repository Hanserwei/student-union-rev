package com.studentunion.incentive.infrastructure.operations;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.application.operations.view.AdminIncentiveStats;

/** 运营快照来自激励模块的余额、配置与 UTC 发言日账。 */
@Repository
@Transactional(readOnly = true)
public class IncentiveStatsReader {
    private final JdbcClient jdbc;
    private final Clock clock;

    IncentiveStatsReader(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** 已结束且有采集记录的日期才可能欠结；空榜已结日期也计入最近结算日。 */
    public AdminIncentiveStats stats() {
        Instant now = clock.instant();
        return jdbc.sql("""
                SELECT count(*) AS total_accounts,
                       coalesce(sum(available_points), 0) AS total_available_points,
                       coalesce(sum(frozen_points), 0) AS total_frozen_points,
                       (SELECT count(*) FROM incentive_activity
                        WHERE publish_status = 'PUBLISHED' AND starts_at <= :now AND :now < ends_at) AS active_activities,
                       (SELECT count(*) FROM incentive_task WHERE enabled) AS enabled_tasks,
                       (SELECT count(DISTINCT s.stat_date) FROM speech_daily_stat s WHERE s.stat_date < :today
                          AND NOT EXISTS (SELECT 1 FROM speech_settlement_day d WHERE d.stat_date = s.stat_date))
                          AS unsettled_speech_days,
                       (SELECT max(stat_date) FROM speech_settlement_day) AS latest_settled_speech_date
                FROM incentive_account
                """).param("now", Timestamp.from(now)).param("today", LocalDate.ofInstant(now, ZoneOffset.UTC))
                .query(AdminIncentiveStats.class).single();
    }
}
