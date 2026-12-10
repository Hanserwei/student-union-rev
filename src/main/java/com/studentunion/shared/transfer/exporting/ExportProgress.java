package com.studentunion.shared.transfer.exporting;

import java.util.UUID;

import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.transfer.TransferProperties;
import com.studentunion.shared.transfer.job.TransferExecutionService;
import com.studentunion.shared.transfer.job.TransferJobReader;

/** 相互独立的取数批次与进度间隔。每次进入下一批之前先检查是否应停止。 */
final class ExportProgress {
    private final UUID id;
    private final TransferProperties config;
    private final TransferExecutionService jobs;
    private final TransferJobReader reader;
    private long count;

    ExportProgress(UUID id, TransferProperties config, TransferExecutionService jobs, TransferJobReader reader) {
        this.id = id;
        this.config = config;
        this.jobs = jobs;
        this.reader = reader;
    }

    void checkpoint() {
        if (Thread.currentThread().isInterrupted() || !reader.running(id))
            throw new ConflictException("导出任务已停止");
    }

    void rowWritten() {
        count++;
        if (count % config.progressInterval() == 0)
            jobs.progress(id, count);
    }

    long count() { return count; }
}
