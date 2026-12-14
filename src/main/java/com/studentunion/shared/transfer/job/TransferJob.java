package com.studentunion.shared.transfer.job;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.shared.error.ConflictException;

/** 任务的可变生命周期聚合。提交参数由创建事务一次写入，后续仓储保存只更新此聚合的字段。 */
@Table("admin_data_transfer_job")
final class TransferJob {
    @Id
    private final UUID id;
    @Version
    private @Nullable Long version;
    private TransferStatus status = TransferStatus.PENDING;
    private long processedRows;
    private long failedRows;
    private @Nullable Long totalRows;
    private @Nullable String resultFilePath;
    private @Nullable String errorFilePath;
    private long fileSizeBytes;
    private @Nullable Long durationMs;
    private @Nullable String errorMessage;
    private @Nullable Instant startedAt;
    private @Nullable Instant finishedAt;

    TransferJob(UUID id) {
        this.id = id;
    }

    void start(Instant now) {
        if (status != TransferStatus.PENDING)
            throw new ConflictException("任务已被领取或取消");
        status = TransferStatus.RUNNING;
        startedAt = now;
    }

    void progress(long processed, long failed) {
        requireRunning();
        if (processed < processedRows || failed < failedRows || failed > processed) {
            throw new IllegalArgumentException("任务计数不能回退，错误行数不能超过已处理行数");
        }
        processedRows = processed;
        failedRows = failed;
    }

    void succeed(long rows, @Nullable String result, @Nullable String errors, long bytes, Instant now) {
        progress(rows, failedRows);
        resultFilePath = result;
        errorFilePath = errors;
        totalRows = rows;
        fileSizeBytes = bytes;
        finish(TransferStatus.SUCCEEDED, now);
    }

    void fail(String message, Instant now) {
        requireRunning();
        errorMessage = message;
        finish(TransferStatus.FAILED, now);
    }

    void cancel(long expectedVersion, Instant now) {
        if (!Objects.equals(version, expectedVersion))
            throw new ConflictException("任务版本已变更，请刷新后再取消");
        if (!status.active())
            throw new ConflictException("任务已经结束");
        finish(TransferStatus.CANCELLED, now);
    }

    void expire() {
        resultFilePath = null;
        errorFilePath = null;
    }

    void requireRunning() {
        if (status != TransferStatus.RUNNING)
            throw new ConflictException("任务已停止");
    }

    TransferStatus status() {
        return status;
    }

    /** 完成审计使用当前行锁下的已提交拒绝计数，无须再次读取任务详情。 */
    long failedRows() {
        return failedRows;
    }

    private void finish(TransferStatus terminal, Instant now) {
        status = terminal;
        finishedAt = now;
        durationMs = startedAt == null ? 0L : Math.max(0, Duration.between(startedAt, now).toMillis());
    }
}
