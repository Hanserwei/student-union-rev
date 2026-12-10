package com.studentunion.shared.transfer.execution;

import java.io.IOException;
import java.nio.channels.FileLock;
import java.util.UUID;

import jakarta.annotation.PreDestroy;
import org.jspecify.annotations.Nullable;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.studentunion.shared.transfer.TransferProperties;
import com.studentunion.shared.transfer.files.TransferCleanup;
import com.studentunion.shared.transfer.files.TransferWorkspace;
import com.studentunion.shared.transfer.job.TransferDirection;
import com.studentunion.shared.transfer.job.TransferExecutionService;
import com.studentunion.shared.transfer.job.TransferJobReader;

/** 持有工作卷独占锁的进程领取持久队列。其他同卷实例仍可提交、取消及下载。 */
@Component
@EnableScheduling
class TransferDispatcher {
    private final TransferLane exports;
    private final TransferLane imports;
    private final TransferRunner runner;
    private final TransferCleanup cleanup;
    private final TransferWorkspace files;
    private final TransferJobReader reader;
    private final TransferExecutionService jobs;
    private @Nullable FileLock ownership;
    private boolean ready;
    private boolean closed;

    TransferDispatcher(TransferProperties config, TransferRunner runner, TransferCleanup cleanup,
            TransferWorkspace files, TransferJobReader reader, TransferExecutionService jobs) {
        exports = new TransferLane("export", config.exportConcurrency());
        imports = new TransferLane("import", config.importConcurrency());
        this.runner = runner;
        this.cleanup = cleanup;
        this.files = files;
        this.reader = reader;
        this.jobs = jobs;
    }

    @Scheduled(fixedDelayString = "${app.transfer.poll-interval:1s}")
    synchronized void dispatch() throws IOException {
        if (closed)
            return;
        if (ownership == null)
            ownership = files.tryOwn();
        if (ownership == null)
            return;
        if (!ready) {
            recoverInterrupted();
            ready = true;
        }
        dispatch(TransferDirection.EXPORT, exports);
        dispatch(TransferDirection.IMPORT, imports);
    }

    @Scheduled(fixedDelayString = "${app.transfer.cleanup-interval:15m}", initialDelayString = "${app.transfer.cleanup-interval:15m}")
    synchronized void clean() throws IOException {
        if (ready && !closed) {
            recoverInterrupted();
            cleanup.sweep();
        }
    }

    /** 同时覆盖进程退出和数据库短时断开导致失败状态尚未保存的情况。 */
    private void recoverInterrupted() {
        for (UUID id : reader.interrupted()) {
            if (!exports.owns(id) && !imports.owns(id)) {
                jobs.fail(id, "服务中断，可用相同参数或原文件重新提交");
                files.discard(id);
            }
        }
    }

    private void dispatch(TransferDirection direction, TransferLane lane) {
        int available = lane.available();
        if (available > 0)
            reader.pending(direction, available).forEach(id -> lane.execute(id, () -> runner.run(id)));
    }

    @PreDestroy
    synchronized void stop() throws IOException {
        closed = true;
        try {
            exports.close();
            imports.close();
        } finally {
            if (ownership != null)
                ownership.channel().close();
        }
    }
}
