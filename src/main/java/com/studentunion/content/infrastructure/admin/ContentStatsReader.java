package com.studentunion.content.infrastructure.admin;

import java.sql.Timestamp;
import java.time.Clock;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.content.application.admin.view.AdminContentStats;
import com.studentunion.shared.domain.CityCode;

/** 管理工作台从四类内容的本模块表读取同一时刻的统计快照。 */
@Repository
@Transactional(readOnly = true)
public class ContentStatsReader {
    private final JdbcClient jdbc;
    private final Clock clock;

    ContentStatsReader(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** 省略城市时汇总全站；指定城市时，通知与 FAQ 包含可在该城展示的全站条目。 */
    public AdminContentStats stats(@Nullable CityCode city) {
        return jdbc.sql("""
                SELECT (SELECT count(*) FROM site_notice
                        WHERE enabled AND starts_at <= :now AND (ends_at IS NULL OR :now < ends_at)
                          AND (CAST(:city AS text) IS NULL OR city_code IS NULL OR city_code = :city)) AS active_notices,
                       count(*) FILTER (WHERE publish_status = 'PUBLISHED') AS published_announcements,
                       count(*) FILTER (WHERE publish_status = 'DRAFT') AS draft_announcements,
                       (SELECT count(*) FROM faq_item WHERE publish_status = 'PUBLISHED'
                          AND (CAST(:city AS text) IS NULL OR city_code IS NULL OR city_code = :city)) AS published_faqs,
                       (SELECT count(*) FROM entertainment_post WHERE publish_status = 'PUBLISHED'
                          AND (CAST(:city AS text) IS NULL OR city_code = :city)) AS published_entertainments
                FROM announcement WHERE CAST(:city AS text) IS NULL OR city_code = :city
                """).param("city", city == null ? null : city.value()).param("now", Timestamp.from(clock.instant()))
                .query(AdminContentStats.class).single();
    }
}
