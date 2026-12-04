package com.studentunion.media.infrastructure;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 凭证与后续文件检测、元数据清理任务在同一事务登记，单个资产只对应一个处理任务。 */
@Repository
public class MediaProcessingQueue {

    private final JdbcClient jdbc;

    MediaProcessingQueue(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 新任务立即具备运行资格，实际处理前资产保持 PENDING 且不能公开读取。 */
    public void enqueue(UUID assetId, Instant now) {
        jdbc.sql("""
                INSERT INTO media_processing_job(id, asset_id, job_type, status, next_run_at, created_at, updated_at)
                VALUES (:id, :asset, 'SANITIZE_AND_PROCESS', 'PENDING', :now, :now, :now)
                """).param("id", UUID.randomUUID()).param("asset", assetId).param("now", Timestamp.from(now)).update();
    }

    /** 在调用方持有资产和任务行锁的事务中清空重试计数，令处理器可立即重新领取。 */
    public void requeue(UUID jobId, UUID assetId, Instant now) {
        Timestamp timestamp = Timestamp.from(now);
        jdbc.sql("""
                UPDATE media_processing_job SET status='PENDING', attempts=0, last_error=NULL, next_run_at=?, updated_at=?
                WHERE id=?
                """).params(timestamp, timestamp, jobId).update();
        jdbc.sql("UPDATE media_asset SET processing_status='PENDING', version=version+1 WHERE id=?").param(assetId).update();
    }
}
