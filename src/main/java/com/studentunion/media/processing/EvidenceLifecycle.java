package com.studentunion.media.processing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.media.application.MediaProperties;
import com.studentunion.media.domain.BinaryObjectStorage;

/** 每次事务锁定一份资产，跨实例跳过已被领取的行。预览从数据库就绪后方可读取。 */
@Service
public class EvidenceLifecycle {
    private final JdbcClient jdbc;
    private final BinaryObjectStorage objects;
    private final MediaProperties properties;
    private final Clock clock;

    EvidenceLifecycle(JdbcClient jdbc, BinaryObjectStorage objects, MediaProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.objects = objects;
        this.properties = properties;
        this.clock = clock;
    }

    /** 处理一份到期重试任务。读取和编码失败时保留有界重试次数，并保存脱敏原因。 */
    @Transactional
    public boolean processNext() {
        Timestamp now = Timestamp.from(clock.instant());
        Optional<Job> next = jdbc.sql("""
                SELECT a.id, a.object_key, j.attempts, j.max_attempts
                FROM media_processing_job j JOIN media_asset a ON a.id=j.asset_id
                WHERE j.status='PENDING' AND j.next_run_at<=? AND a.retention_expires_at>?
                  AND a.access_level='PRIVATE_REVIEW_EVIDENCE' AND a.purged_at IS NULL
                ORDER BY j.next_run_at,j.id LIMIT 1 FOR UPDATE OF a,j SKIP LOCKED
                """).params(now, now).query(Job.class).optional();
        if (next.isEmpty()) {
            return false;
        }
        Job job = next.get();
        boolean success;
        try {
            byte[] original = objects.read(job.objectKey(), Math.toIntExact(properties.maxFileSize().toBytes()));
            objects.savePreview(job.objectKey(), PrivatePreviewEncoder.encode(original));
            success = true;
        } catch (IOException | UncheckedIOException | IllegalArgumentException failure) {
            success = false;
        }
        complete(job, success, now);
        return true;
    }

    private void complete(Job job, boolean success, Timestamp now) {
        boolean exhausted = job.attempts() + 1 >= job.maxAttempts();
        String status = success ? "SUCCEEDED" : exhausted ? "FAILED" : "PENDING";
        jdbc.sql("""
                UPDATE media_processing_job SET status=?, attempts=attempts+1, next_run_at=?, updated_at=?, last_error=?
                WHERE asset_id=?
                """).params(status, Timestamp.from(now.toInstant().plusSeconds(30)), now,
                        success ? null : "凭证读取或重编码失败", job.id()).update();
        jdbc.sql("UPDATE media_asset SET processing_status=?, version=version+1 WHERE id=?")
                .params(success ? "READY" : exhausted ? "FAILED" : "PENDING", job.id()).update();
    }

    /** 到期后销毁原件及预览，保留审核历史外键。文件删除幂等，崩溃后仍可继续处理。 */
    @Transactional
    public boolean purgeNext() {
        Timestamp now = Timestamp.from(clock.instant());
        Optional<ExpiredObject> found = jdbc.sql("""
                SELECT id,object_key FROM media_asset WHERE access_level='PRIVATE_REVIEW_EVIDENCE'
                  AND retention_expires_at<=? AND purged_at IS NULL
                ORDER BY retention_expires_at,id LIMIT 1 FOR UPDATE SKIP LOCKED
                """).param(now).query(ExpiredObject.class).optional();
        return purge(found, now);
    }

    /** 超出认领窗口的未绑定上传逐份销毁，与报告绑定竞争同一资产行锁。 */
    @Transactional
    public boolean purgeNextOrphan() {
        Instant now = clock.instant();
        Optional<ExpiredObject> found = jdbc.sql("""
                SELECT id,object_key FROM media_asset WHERE access_level='PRIVATE_REVIEW_EVIDENCE'
                  AND bound_owner_id IS NULL AND purged_at IS NULL AND created_at<=?
                ORDER BY created_at,id LIMIT 1 FOR UPDATE SKIP LOCKED
                """).param(Timestamp.from(now.minus(properties.orphanRetention()))).query(ExpiredObject.class).optional();
        return purge(found, Timestamp.from(now));
    }

    private boolean purge(Optional<ExpiredObject> found, Timestamp now) {
        if (found.isEmpty()) {
            return false;
        }
        ExpiredObject expired = found.get();
        objects.delete(expired.objectKey());
        objects.delete(BinaryObjectStorage.previewKey(expired.objectKey()));
        // 未绑定私有资产的数据库约束要求保留 claim_token_hash。purged_at 永久阻断认领并保留审计关联。
        jdbc.sql("UPDATE media_asset SET purged_at=?, version=version+1 WHERE id=?").params(now, expired.id()).update();
        jdbc.sql("DELETE FROM media_processing_job WHERE asset_id=?").param(expired.id()).update();
        return true;
    }

    /**
     * 持锁领取的凭证处理任务。更新任务和资产时共用资产标识。
     *
     * @param id 被锁定的私有凭证资产 UUID，用于更新任务及资产记录
     * @param objectKey 在私有存储中定位原件的服务端对象键
     * @param attempts 领取本次处理前已执行的次数
     * @param maxAttempts 允许的总尝试次数，决定本次失败后是否停止重试
     */
    private record Job(
            UUID id,
            String objectKey,
            int attempts,
            int maxAttempts) {}

    /**
     * 已持有行锁、可以销毁原件及预览的私有凭证。
     *
     * @param id 本次锁定并准备销毁的凭证资产 UUID
     * @param objectKey 原件的私有存储键，预览键由它派生
     */
    private record ExpiredObject(UUID id, String objectKey) {}
}
