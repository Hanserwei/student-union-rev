package com.studentunion.shared.transfer.web;

import java.io.IOException;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.export.ExportFormat;
import com.studentunion.shared.transfer.ImportWriteStrategy;
import com.studentunion.shared.transfer.TransferProperties;
import com.studentunion.shared.transfer.TransferRegistry;
import com.studentunion.shared.transfer.files.TransferWorkspace;
import com.studentunion.shared.transfer.job.TransferCommandService;
import com.studentunion.shared.transfer.job.TransferDirection;
import com.studentunion.shared.transfer.job.TransferJobView;
import com.studentunion.shared.transfer.job.TransferParameters;
import com.studentunion.shared.transfer.job.TransferTask;
import com.studentunion.shared.web.trace.RequestIdFilter;

/** 先完成输入落盘再发布任务。上传网络和文件复制都不占用数据库事务。 */
@Service
class TransferSubmissionService {
    private final TransferRegistry datasets;
    private final TransferProperties config;
    private final TransferWorkspace files;
    private final TransferCommandService commands;

    TransferSubmissionService(TransferRegistry datasets, TransferProperties config, TransferWorkspace files,
            TransferCommandService commands) {
        this.datasets = datasets;
        this.config = config;
        this.files = files;
        this.commands = commands;
    }

    TransferJobView export(TransferExportRequest request) {
        String dataset = datasets.exporter(request.dataset()).dataset();
        var params = new TransferParameters(Objects.requireNonNullElse(request.readStrategy(), config.readStrategy()),
                null, request.from(), request.to());
        return commands.submit(new TransferTask(UUID.randomUUID(), TransferDirection.EXPORT, dataset,
                request.format(), params, RequestIdFilter.currentOrNew()), 0);
    }

    TransferJobView upload(String dataset, MultipartFile file, @Nullable ImportWriteStrategy strategy)
            throws IOException {
        datasets.importer(dataset);
        if (file.isEmpty())
            throw new BusinessException("导入文件不能为空");
        String name = Objects.toString(file.getOriginalFilename(), "").toLowerCase(Locale.ROOT);
        ExportFormat format;
        if (name.endsWith(".csv"))
            format = ExportFormat.CSV;
        else if (name.endsWith(".xlsx"))
            format = ExportFormat.XLSX;
        else
            throw new BusinessException("导入文件仅支持 .csv 和 .xlsx");
        var params = new TransferParameters(null, Objects.requireNonNullElse(strategy, config.writeStrategy()), null,
                null);
        var task = new TransferTask(UUID.randomUUID(), TransferDirection.IMPORT, dataset, format, params,
                RequestIdFilter.currentOrNew());
        return files.receive(task.id(), format, file, bytes -> commands.submit(task, bytes));
    }

    TransferJobView cancel(UUID id, long version) {
        TransferJobView view = commands.cancel(id, version);
        // 排队中的上传没有工作线程负责释放；运行中的输入须等读取器关闭。
        if (view.startedAt() == null)
            files.discard(id);
        return view;
    }
}
