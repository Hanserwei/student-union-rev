package com.studentunion.media.infrastructure;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.media.ReviewEvidenceSummary;
import com.studentunion.shared.domain.CityCode;

/** 仅按报告归属、城市、私有级别和保留期投影审核元数据，查询不读取二进制对象键。 */
@Repository
public class EvidenceMetadataReader {

    private final JdbcClient jdbc;

    EvidenceMetadataReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 调用方已检查主体的城市审核权限，超出保留期限的凭证不再返回。 */
    public List<ReviewEvidenceSummary> list(UUID reportId, CityCode city, Instant now) {
        return jdbc.sql("""
                SELECT id, content_type, size_bytes, processing_status, created_at
                FROM media_asset
                WHERE access_level = 'PRIVATE_REVIEW_EVIDENCE'
                  AND bound_owner_type = 'REPORT' AND bound_owner_id = :reportId
                  AND purged_at IS NULL AND city_code = :city AND retention_expires_at > :now
                ORDER BY created_at, id
                """).param("reportId", reportId).param("city", city.value()).param("now", Timestamp.from(now))
                .query((row, index) -> new ReviewEvidenceSummary(row.getObject("id", UUID.class),
                        row.getString("content_type"), row.getLong("size_bytes"), row.getString("processing_status"),
                        row.getTimestamp("created_at").toInstant())).list();
    }
}
