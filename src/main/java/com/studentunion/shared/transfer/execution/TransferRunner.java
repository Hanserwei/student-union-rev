package com.studentunion.shared.transfer.execution;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.UUID;

import org.apache.poi.util.DefaultTempFileCreationStrategy;
import org.apache.poi.util.TempFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.jdbc.BackgroundAuditor;
import com.studentunion.shared.transfer.exporting.LargeExportEngine;
import com.studentunion.shared.transfer.files.TransferWorkspace;
import com.studentunion.shared.transfer.importing.LargeImportEngine;
import com.studentunion.shared.transfer.job.TransferDirection;
import com.studentunion.shared.transfer.job.TransferExecutionService;
import com.studentunion.shared.transfer.job.TransferJobReader;
import com.studentunion.shared.transfer.job.TransferStatus;
import com.studentunion.shared.transfer.job.TransferTask;
import com.studentunion.shared.web.trace.RequestIdFilter;

/** 文件先关闭再发布，任何批次取消或异常都会删除未放行的附件和上传原件。 */
@Component
final class TransferRunner {
    private static final Logger log = LoggerFactory.getLogger(TransferRunner.class);
    private final TransferExecutionService jobs;
    private final TransferJobReader reader;
    private final TransferWorkspace files;
    private final LargeExportEngine exports;
    private final LargeImportEngine imports;

    TransferRunner(TransferExecutionService jobs, TransferJobReader reader, TransferWorkspace files,
            LargeExportEngine exports, LargeImportEngine imports) {
        this.jobs = jobs;
        this.reader = reader;
        this.files = files;
        this.exports = exports;
        this.imports = imports;
    }

    void run(UUID id) {
        jobs.start(id).ifPresent(task -> BackgroundAuditor.run(task.createdBy(), () -> {
            try (var trace = MDC.putCloseable(RequestIdFilter.MDC_KEY, task.traceId())) {
                process(task);
            } catch (Exception failure) {
                // 若在提交完成的响应途中断线，先复核提交结果，避免删除已经发布的文件。
                TransferStatus status = reader.detail(id).status();
                if (status == TransferStatus.SUCCEEDED)
                    return;
                if (status == TransferStatus.RUNNING) {
                    log.error("传输任务失败 jobId={} traceId={}", id, task.traceId(), failure);
                    jobs.fail(id, publicMessage(failure));
                }
                files.discard(id);
            }
        }));
    }

    private void process(TransferTask task) throws IOException, SQLException {
        boolean export = task.direction() == TransferDirection.EXPORT;
        Path directory = export ? files.create(task.id()) : files.directory(task.id());
        Path scratch = Files.createDirectory(directory.resolve("scratch"));
        // SXSSF 会为每张表写中间文件，只覆盖当前工作线程的策略，避免影响同步下载或其他任务。
        TempFile.setThreadLocalTempFileCreationStrategy(new DefaultTempFileCreationStrategy(scratch.toFile()));
        String result = export ? TransferWorkspace.resultName(task.format()) : null;
        Path input = directory.resolve(TransferWorkspace.inputName(task.format()));
        Path artifact = result == null ? input : directory.resolve(result);
        long rows;
        try {
            rows = export ? exports.write(task, artifact) : imports.read(task, directory, scratch);
        } finally {
            TempFile.setThreadLocalTempFileCreationStrategy(null);
            files.discardScratch(task.id());
        }
        long bytes = Files.size(artifact);
        if (!export)
            Files.delete(input);
        String errors = Files.exists(directory.resolve(TransferWorkspace.ERRORS)) ? TransferWorkspace.ERRORS : null;
        if (result == null && errors == null)
            files.discard(task.id());
        jobs.complete(task, rows, result, errors, bytes);
    }

    private static String publicMessage(Exception failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof BusinessException business)
                return business.getMessage();
        }
        return "任务处理失败，可通过追踪标识查询服务端日志";
    }
}
