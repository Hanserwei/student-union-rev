package com.studentunion.shared.transfer.job;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.transfer.ImportRejection;

/** 为后台线程提供短事务边界，禁止在文件解析或整个导出期间持有任务行锁。 */
@Service
@Transactional
public class TransferExecutionService {
    private final TransferJobRepository jobs;
    private final TransferJobReader reader;
    private final Clock clock;

    TransferExecutionService(TransferJobRepository jobs, TransferJobReader reader, Clock clock) {
        this.jobs = jobs;
        this.reader = reader;
        this.clock = clock;
    }

    /** 取消与其他领取者均可先于调度快照生效，只允许一次 PENDING → RUNNING。 */
    public Optional<TransferTask> start(UUID id) {
        TransferJob job = jobs.lock(id).orElseThrow();
        if (job.status() != TransferStatus.PENDING)
            return Optional.empty();
        job.start(clock.instant());
        jobs.save(job);
        TransferJobView view = reader.detail(id);
        return Optional.of(
                new TransferTask(id, view.direction(), view.dataset(), view.format(), view.params(), view.traceId()));
    }

    /** 在导出游标连接之外发布绝对进度。 */
    public void progress(UUID id, long count) {
        if (jobs.exportProgress(id, count) != 1)
            throw new ConflictException("任务已停止或进度已变更");
    }

    /** 批写、取消检查和计数在同一事务，回执仅在事务成功后交给文件线程。 */
    public List<ImportRejection> importBatch(UUID id, int size, Supplier<List<ImportRejection>> batch) {
        if (!reader.running(id))
            throw new ConflictException("导入任务已停止");
        List<ImportRejection> rejected = batch.get();
        // 取消可能在资格校验或批写时提交。末尾条件更新未命中会回滚本批所有业务写入。
        if (jobs.importProgress(id, size, rejected.size()) != 1)
            throw new ConflictException("导入任务已停止");
        return rejected;
    }

    /** 文件关闭且可完整读取后才发布下载入口，取消优先于未提交的完成状态。 */
    public void complete(UUID id, long rows, @Nullable String result, @Nullable String errors, long bytes) {
        TransferJob job = jobs.lock(id).orElseThrow();
        job.succeed(rows, result, errors, bytes, clock.instant());
        jobs.save(job);
    }

    /** 保留已提交的计数，并且不覆盖人工取消。 */
    public void fail(UUID id, String message) {
        TransferJob job = jobs.lock(id).orElseThrow();
        if (job.status() == TransferStatus.RUNNING) {
            job.fail(message, clock.instant());
            jobs.save(job);
        }
    }

    /** 清扫器在删除已过期文件后移除数据库内的引用。 */
    public void expire(UUID id) {
        jobs.lock(id).filter(job -> !job.status().active()).ifPresent(job -> {
            job.expire();
            jobs.save(job);
        });
    }
}
