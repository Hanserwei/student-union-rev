package com.studentunion.shared.system;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.stereotype.Repository;

import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;

@Repository
class PublicationQueries {
    // serialized_event 属于消费者的私有载荷，显式列投影保证它不会进入运维查询、序列化或日志。
    // 旧版发布行的空状态与尝试数沿用 Modulith 2.2 的 JDBC 读取语义。
    private static final String METADATA = """
            SELECT id, listener_id, event_type, coalesce(status,
                CASE WHEN completion_date IS NULL THEN 'PROCESSING' ELSE 'COMPLETED' END) AS status,
                publication_date, last_resubmission_date, coalesce(completion_attempts,0) AS completion_attempts
            """;
    private static final String UNFINISHED = " FROM event_publication WHERE completion_date IS NULL";
    private static final String OLDEST_FIRST = " ORDER BY publication_date, id";
    private final JdbcClient jdbc;

    PublicationQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    PageResult<PublicationMetadata> incomplete(@Nullable IncompletePublicationStatus status, @Nullable String eventType,
            @Nullable String listenerId, PageQuery page) {
        StringBuilder where = new StringBuilder(UNFINISHED);
        Map<String, Object> bindings = new HashMap<>();
        if (status != null) {
            where.append(" AND coalesce(status,'PROCESSING') = :status");
            bindings.put("status", status.name());
        }
        if (eventType != null) {
            where.append(" AND event_type = :type");
            bindings.put("type", eventType);
        }
        if (listenerId != null) {
            where.append(" AND listener_id = :listener");
            bindings.put("listener", listenerId);
        }
        long total = jdbc.sql("SELECT count(*)" + where).params(bindings).query(Long.class).single();
        List<PublicationMetadata> rows = jdbc.sql(METADATA + where + OLDEST_FIRST + " LIMIT :size OFFSET :offset")
                .params(bindings).param("size", page.size()).param("offset", page.offset()).query(this::read).list();
        return new PageResult<>(rows, page, total);
    }

    PublicationMetadata metadata(UUID id) {
        return jdbc.sql(METADATA + " FROM event_publication WHERE id=?")
                .param(id).query(this::read).optional().orElseThrow(() -> new ResourceNotFoundException("事件发布记录不存在"));
    }

    PublicationStats stats(Instant now) {
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE completion_date IS NULL) AS incomplete_count,
                       count(*) FILTER (WHERE completion_date IS NULL AND status='FAILED') AS failed_count,
                       count(*) FILTER (WHERE completion_date IS NULL AND coalesce(status,'PROCESSING')='PROCESSING')
                           AS processing_count,
                       count(*) FILTER (WHERE completion_date IS NULL AND status IN ('PUBLISHED','RESUBMITTED')
                           AND coalesce(last_resubmission_date, publication_date) < :stale) AS stale_published_count,
                       count(*) FILTER (WHERE completion_date BETWEEN :yesterday AND :now
                           AND coalesce(status,'COMPLETED')='COMPLETED') AS completed_last24h_count
                FROM event_publication
                """).param("stale", Timestamp.from(now.minusSeconds(300))).param("now", Timestamp.from(now))
                .param("yesterday", Timestamp.from(now.minusSeconds(86_400))).query(PublicationStats.class).single();
    }

    private PublicationMetadata read(ResultSet rs, int index) throws SQLException {
        Timestamp resubmitted = rs.getTimestamp("last_resubmission_date");
        return new PublicationMetadata(rs.getObject("id", UUID.class), rs.getString("listener_id"),
                rs.getString("event_type"), Status.valueOf(rs.getString("status")),
                rs.getTimestamp("publication_date").toInstant(), resubmitted == null ? null : resubmitted.toInstant(),
                rs.getInt("completion_attempts"));
    }
}
