package com.studentunion.media.infrastructure.admin;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.media.application.MediaProperties;
import com.studentunion.media.application.admin.view.EvidencePurgeResult;
import com.studentunion.media.application.admin.view.MediaOpsStats;
import com.studentunion.shared.domain.CityCode;

/** 同一 UTC 时点统计待处理队列，与销毁扫描使用相同的保留期边界。 */
@Repository
@Transactional(readOnly = true)
public class MediaOpsStatsReader {
    private static final String PRIVATE_ASSETS = " FROM media_asset WHERE access_level = 'PRIVATE_REVIEW_EVIDENCE'";
    private static final String UNPURGED = PRIVATE_ASSETS + " AND purged_at IS NULL";
    private static final String EXPIRED = UNPURGED + " AND retention_expires_at <= :now";
    private static final String ORPHAN = UNPURGED + " AND bound_owner_id IS NULL AND created_at <= :cutoff";
    private final JdbcClient jdbc;
    private final MediaProperties properties;
    private final Clock clock;

    MediaOpsStatsReader(JdbcClient jdbc, MediaProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    /** 每个统计量均按显式城市归属取数；匿名拒绝也计入全站总量。 */
    public MediaOpsStats stats(@Nullable CityCode city) {
        Instant now = clock.instant();
        String site = city == null ? "" : " AND city_code = :city";
        String sql = """
                SELECT count(*) FILTER (WHERE status = 'PENDING') AS pending_job_count,
                       count(*) FILTER (WHERE status = 'PROCESSING') AS processing_job_count,
                       count(*) FILTER (WHERE status = 'FAILED') AS failed_job_count,
                       (SELECT count(*) %s) AS expired_pending_purge_count,
                       (SELECT count(*) %s) AS orphan_pending_purge_count,
                       (SELECT count(*) FROM media_access_audit_log WHERE NOT granted
                         AND occurred_at >= :yesterday AND occurred_at <= :now %s) AS denied_access_last24h_count
                FROM media_processing_job j JOIN media_asset a ON a.id = j.asset_id
                WHERE a.access_level = 'PRIVATE_REVIEW_EVIDENCE' %s
                """.formatted(EXPIRED + site, ORPHAN + site, site, site);
        JdbcClient.StatementSpec query = jdbc.sql(sql).param("now", Timestamp.from(now))
                .param("cutoff", Timestamp.from(now.minus(properties.orphanRetention())))
                .param("yesterday", Timestamp.from(now.minus(Duration.ofDays(1))));
        if (city != null) {
            query = query.param("city", city.value());
        }
        return query.query(MediaOpsStats.class).single();
    }

    /** 分批销毁后探测真实剩余候选，包括本轮跳过的锁定行及未启用的孤立清理。 */
    public EvidencePurgeResult remainder(int expired, int orphan) {
        Instant now = clock.instant();
        return jdbc.sql("SELECT EXISTS(SELECT 1" + EXPIRED + "), EXISTS(SELECT 1" + ORPHAN + ")")
                .param("now", Timestamp.from(now))
                .param("cutoff", Timestamp.from(now.minus(properties.orphanRetention())))
                .query((row, i) -> new EvidencePurgeResult(expired, orphan, row.getBoolean(1), row.getBoolean(2)))
                .single();
    }
}
