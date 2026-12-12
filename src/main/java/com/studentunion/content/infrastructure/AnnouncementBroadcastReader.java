package com.studentunion.content.infrastructure;

import java.sql.Timestamp;
import java.time.Clock;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.content.api.AnnouncementBroadcastLookup;
import com.studentunion.content.api.AnnouncementPublication;
import com.studentunion.region.RegionQueryPort;

/** 调度任务到期后只查询当前可见批次，已停用城市的稿件不再播报。 */
@Repository
class AnnouncementBroadcastReader implements AnnouncementBroadcastLookup {
    private final JdbcClient jdbc;
    private final Clock clock;
    private final RegionQueryPort regions;

    AnnouncementBroadcastReader(JdbcClient jdbc, Clock clock, RegionQueryPort regions) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.regions = regions;
    }

    @Override
    public boolean isVisible(AnnouncementPublication publication) {
        return jdbc.sql("""
                SELECT coalesce(city_code, '') AS scope FROM announcement
                WHERE id = ? AND publication_id = ? AND publish_status = 'PUBLISHED' AND published_at <= ?
                """).params(publication.announcementId(), publication.publicationId(), Timestamp.from(clock.instant()))
                .query(String.class).optional().filter(scope -> scope.isEmpty() ||
                        regions.enabledCities().stream().anyMatch(city -> scope.equals(city.cityCode())))
                .isPresent();
    }
}
