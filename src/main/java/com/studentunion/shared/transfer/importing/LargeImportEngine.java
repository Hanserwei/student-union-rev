package com.studentunion.shared.transfer.importing;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;

import org.apache.commons.io.input.BOMInputStream;
import org.apache.fesod.sheet.ExcelReader;
import org.apache.fesod.sheet.FesodSheet;
import org.apache.fesod.sheet.cache.MapCache;
import org.apache.fesod.sheet.support.ExcelTypeEnum;
import org.springframework.stereotype.Component;

import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.export.ExportProperties;
import com.studentunion.shared.transfer.FileImportHandler;
import com.studentunion.shared.transfer.ImportDataset;
import com.studentunion.shared.transfer.LargeImportHandler;
import com.studentunion.shared.transfer.TransferFormat;
import com.studentunion.shared.transfer.TransferProperties;
import com.studentunion.shared.transfer.TransferRegistry;
import com.studentunion.shared.transfer.files.TransferWorkspace;
import com.studentunion.shared.transfer.job.TransferExecutionService;
import com.studentunion.shared.transfer.job.TransferJobReader;
import com.studentunion.shared.transfer.job.TransferTask;

/** 表格导入逐批读取文本单元格。结构化文件由专用处理器通过会话独立提交，二者共用拒绝回执。 */
@Component
public final class LargeImportEngine {
    private final TransferRegistry datasets;
    private final TransferProperties config;
    private final ExportProperties sheets;
    private final TransferExecutionService jobs;
    private final TransferJobReader reader;

    LargeImportEngine(TransferRegistry datasets, TransferProperties config, ExportProperties sheets,
            TransferExecutionService jobs, TransferJobReader reader) {
        this.datasets = datasets;
        this.config = config;
        this.sheets = sheets;
        this.jobs = jobs;
        this.reader = reader;
    }

    /** 按数据集选择表格批写或文件会话，返回包含拒绝项在内的已处理行数。 */
    public long read(TransferTask task, Path directory, Path scratch) throws IOException {
        Path input = directory.resolve(TransferWorkspace.inputName(task.format()));
        if (!Files.isRegularFile(input, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("缺少导入原件");
        ImportDataset dataset = datasets.importer(task.dataset());
        try (var errors = new ImportErrorWorkbook(directory.resolve(TransferWorkspace.ERRORS), dataset.headers(),
                sheets.maxRowsPerSheet())) {
            check(task);
            if (dataset instanceof FileImportHandler structured) {
                var session = new DefaultFileImportSession(task, jobs, errors);
                structured.read(input, session);
                return session.rows();
            }
            LargeImportHandler handler = (LargeImportHandler) dataset;
            var listener = new ImportBatchListener(task.id(), config.batchSize(), handler,
                    Objects.requireNonNull(task.params().writeStrategy()), jobs, errors);
            if (task.format() == TransferFormat.CSV) {
                readCsv(input, listener);
            } else {
                // 默认的大共享字符串缓存依赖进程级临时目录，改用本任务可回收的偏移索引。
                try (var strings = FileSharedStrings.open(scratch, () -> check(task));
                        ExcelReader excel = FesodSheet.read(input.toFile()).excelType(ExcelTypeEnum.XLSX)
                                .headRowNumber(0).ignoreEmptyRow(false)
                                .readCacheSelector(part -> part.getSize() >= 0 && part.getSize() < 5_000_000
                                        ? new MapCache()
                                        : strings)
                                .registerReadListener(listener).build()) {
                    excel.readAll();
                }
            }
            return listener.rows();
        }
    }

    private static void readCsv(Path input, ImportBatchListener listener) throws IOException {
        try (InputStream raw = Files.newInputStream(input, LinkOption.NOFOLLOW_LINKS);
                var checked = new CompleteCsvInput(BOMInputStream.builder().setInputStream(raw).get());
                ExcelReader excel = FesodSheet.read(checked).excelType(ExcelTypeEnum.CSV)
                        .charset(StandardCharsets.UTF_8)
                        .mandatoryUseInputStream(true).headRowNumber(0).ignoreEmptyRow(false)
                        .registerReadListener(listener).build()) {
            excel.readAll();
        }
    }

    private void check(TransferTask task) {
        if (Thread.currentThread().isInterrupted() || !reader.running(task.id()))
            throw new ConflictException("导入任务已停止");
    }
}
