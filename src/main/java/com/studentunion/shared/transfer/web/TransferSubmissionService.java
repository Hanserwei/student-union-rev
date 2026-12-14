package com.studentunion.shared.transfer.web;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.transfer.FileImportHandler;
import com.studentunion.shared.transfer.ImportDataset;
import com.studentunion.shared.transfer.ImportWriteStrategy;
import com.studentunion.shared.transfer.TransferFormat;
import com.studentunion.shared.transfer.TransferProperties;
import com.studentunion.shared.transfer.TransferRegistry;
import com.studentunion.shared.transfer.exporting.TransferExportFormats;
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
    private final CurrentUserResolver actors;

    TransferSubmissionService(TransferRegistry datasets, TransferProperties config, TransferWorkspace files,
            TransferCommandService commands, CurrentUserResolver actors) {
        this.datasets = datasets;
        this.config = config;
        this.files = files;
        this.commands = commands;
        this.actors = actors;
    }

    TransferJobView export(TransferExportRequest request) {
        String dataset = datasets.exporter(request.dataset()).dataset();
        var params = new TransferParameters(Objects.requireNonNullElse(request.readStrategy(), config.readStrategy()),
                null, request.from(), request.to(), Map.of());
        return commands.submit(new TransferTask(UUID.randomUUID(), TransferDirection.EXPORT, dataset,
                TransferExportFormats.fromExport(request.format()), params, creator(), RequestIdFilter.currentOrNew()),
                0);
    }

    TransferJobView upload(String dataset, MultipartFile file, @Nullable ImportWriteStrategy strategy,
            Map<String, String> parameters) throws IOException {
        ImportDataset handler = datasets.importer(dataset);
        // 表格没有预检模式。必须在工作卷接收文件前拒绝所有不适用的参数，避免误发正式任务。
        if (!(handler instanceof FileImportHandler) && !Set.of("writeStrategy").containsAll(parameters.keySet())) {
            throw new BusinessException("表格导入仅支持 writeStrategy 参数，不支持预检或资料包选项");
        }
        if (file.isEmpty())
            throw new BusinessException("导入文件不能为空");
        String name = Objects.toString(file.getOriginalFilename(), "").toLowerCase(Locale.ROOT);
        TransferFormat format = handler.formats().stream().filter(f -> name.endsWith("." + f.extension()))
                .findFirst().orElseThrow(() -> new BusinessException("该数据集仅支持 " + handler.formats()));
        TransferParameters params = handler instanceof FileImportHandler structured
                ? new TransferParameters(null, null, null, null, structured.options(parameters))
                : new TransferParameters(null, Objects.requireNonNullElse(strategy, config.writeStrategy()), null,
                        null, Map.of());
        var task = new TransferTask(UUID.randomUUID(), TransferDirection.IMPORT, dataset, format, params,
                creator(), RequestIdFilter.currentOrNew());
        return files.receive(task.id(), format, file, bytes -> commands.submit(task, bytes));
    }

    TransferJobView cancel(UUID id, long version) {
        TransferJobView view = commands.cancel(id, version);
        // 排队中的上传没有工作线程负责释放；运行中的输入须等读取器关闭。
        if (view.startedAt() == null)
            files.discard(id);
        return view;
    }

    private UUID creator() {
        return UUID.fromString(Objects.requireNonNull(actors.resolve().principalId()));
    }
}
