package com.studentunion.report.infrastructure;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 报告内私有凭证的顺序索引；认领密钥由媒体端口验证，不进入报告表。 */
@Repository
public class ReportEvidenceLinks {
    private final JdbcClient jdbc;

    ReportEvidenceLinks(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 在报告与私有资产已绑定的事务中保留提交顺序。 */
    public void append(UUID reportId, List<UUID> assetIds, Instant createdAt) {
        for (int i = 0; i < assetIds.size(); i++) {
            jdbc.sql("""
                    INSERT INTO report_evidence(report_id, media_asset_id, sort_order, created_at)
                    VALUES (:report, :asset, :position, :created)
                    """).param("report", reportId).param("asset", assetIds.get(i)).param("position", i)
                    .param("created", Timestamp.from(createdAt)).update();
        }
    }
}
