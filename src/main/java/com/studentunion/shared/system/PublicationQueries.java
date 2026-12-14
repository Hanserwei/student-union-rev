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
import com.studentunion.shared.jdbc.JdbcListQuery;

@Repository
class PublicationQueries {
    // serialized_event 属于消费者的私有载荷，显式列投影保证它不会进入运维查询、序列化或日志。
    private static final String METADATA = """
            id, listener_id, event_type, status, publication_date, last_resubmission_date, completion_attempts
            """;
    private static final String UNFINISHED = " FROM event_publication WHERE completion_date IS NULL";
    private static final String OLDEST_FIRST = "publication_date, id";
    private static final String STALE = """
            status IN ('PUBLISHED', 'RESUBMITTED') AND coalesce(last_resubmission_date, publication_date) < :stale
            """;
    private static final String FAILED = "status = 'FAILED'";
    private final JdbcClient jdbc;

    PublicationQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    PageResult<PublicationMetadata> incomplete(@Nullable IncompletePublicationStatus status, @Nullable String eventType,
            @Nullable String listenerId, PageQuery page) {
        StringBuilder where = new StringBuilder(UNFINISHED);
        Map<String, Object> bindings = new HashMap<>();
        if (status != null) {
            where.append(" AND status = :status");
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
        JdbcListQuery query = new JdbcListQuery(where.toString(), OLDEST_FIRST, sql -> jdbc.sql(sql).params(bindings));
        return query.readPage(METADATA, page, this::read);
    }

    PublicationMetadata metadata(UUID id) {
        return jdbc.sql("SELECT " + METADATA + " FROM event_publication WHERE id = ?")
                .param(id).query(this::read).optional().orElseThrow(() -> new ResourceNotFoundException("事件发布记录不存在"));
    }

    /** 先在库内排除正常投递，再按与未完成列表相同的顺序截取前五条。 */
    List<PublicationMetadata> incidents(Instant now) {
        String from = UNFINISHED + " AND (" + FAILED + " OR (" + STALE + "))";
        JdbcListQuery query = new JdbcListQuery(from, OLDEST_FIRST,
                sql -> jdbc.sql(sql).param("stale", cutoff(now)));
        return query.first(METADATA, 5).query(this::read).list();
    }

    PublicationStats stats(Instant now) {
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE completion_date IS NULL) AS incomplete_count,
                       count(*) FILTER (WHERE completion_date IS NULL AND %s) AS failed_count,
                       count(*) FILTER (WHERE completion_date IS NULL AND status = 'PROCESSING')
                           AS processing_count,
                       count(*) FILTER (WHERE completion_date IS NULL AND %s) AS stale_published_count,
                       count(*) FILTER (WHERE completion_date BETWEEN :yesterday AND :now
                           AND status = 'COMPLETED') AS completed_last24h_count
                FROM event_publication
                """.formatted(FAILED, STALE)).param("stale", cutoff(now)).param("now", Timestamp.from(now))
                .param("yesterday", Timestamp.from(now.minusSeconds(86_400))).query(PublicationStats.class).single();
    }

    private static Timestamp cutoff(Instant now) {
        return Timestamp.from(now.minusSeconds(300));
    }

    private PublicationMetadata read(ResultSet rs, int index) throws SQLException {
        Timestamp resubmitted = rs.getTimestamp("last_resubmission_date");
        return new PublicationMetadata(rs.getObject("id", UUID.class), rs.getString("listener_id"),
                rs.getString("event_type"), Status.valueOf(rs.getString("status")),
                rs.getTimestamp("publication_date").toInstant(), resubmitted == null ? null : resubmitted.toInstant(),
                rs.getInt("completion_attempts"));
    }
}
