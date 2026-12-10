package com.studentunion.shared.transfer.importing;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.fesod.sheet.context.AnalysisContext;
import org.apache.fesod.sheet.read.listener.ReadListener;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.transfer.ImportRow;
import com.studentunion.shared.transfer.ImportWriteStrategy;
import com.studentunion.shared.transfer.LargeImportHandler;
import com.studentunion.shared.transfer.job.TransferExecutionService;

/** 保留工作表内物理行号，逐张验表头；一个批次提交成功才累计行数及写出错误明细。 */
final class ImportBatchListener implements ReadListener<Map<Integer, String>> {
    private final UUID id;
    private final int batchSize;
    private final LargeImportHandler handler;
    private final ImportWriteStrategy strategy;
    private final TransferExecutionService jobs;
    private final ImportErrorWorkbook errors;
    private final List<ImportRow> buffer = new ArrayList<>();
    private long rows;
    private boolean header;

    ImportBatchListener(UUID id, int batchSize, LargeImportHandler handler, ImportWriteStrategy strategy,
            TransferExecutionService jobs, ImportErrorWorkbook errors) {
        this.id = id;
        this.batchSize = batchSize;
        this.handler = handler;
        this.strategy = strategy;
        this.jobs = jobs;
        this.errors = errors;
    }

    @Override
    public void invoke(Map<Integer, String> data, AnalysisContext context) {
        int index = context.readRowHolder().getRowIndex();
        int width = handler.headers().size();
        List<String> cells = new ArrayList<>(width);
        for (int i = 0; i < width; i++) {
            String cell = data.get(i);
            cells.add(cell == null ? "" : cell);
        }
        if (data.entrySet().stream()
                .anyMatch(e -> e.getKey() >= width && e.getValue() != null && !e.getValue().isBlank())) {
            cells.add("");
        }
        if (index == 0) {
            cells.set(0, cells.getFirst().replaceFirst("^\uFEFF", ""));
            if (!cells.equals(handler.headers()))
                throw new BusinessException("导入表头应为 " + String.join(", ", handler.headers()));
            header = true;
        } else {
            if (!header)
                throw new BusinessException("导入文件缺少首行表头");
            buffer.add(new ImportRow(context.readSheetHolder().getSheetNo() + 1, index + 1, cells));
            if (buffer.size() == batchSize)
                flush();
        }
    }

    @Override
    public void doAfterAllAnalysed(AnalysisContext context) {
        if (!header)
            throw new BusinessException("导入文件缺少首行表头");
        flush();
        header = false;
    }

    long rows() { return rows; }

    private void flush() {
        if (buffer.isEmpty())
            return;
        if (Thread.currentThread().isInterrupted())
            throw new ConflictException("导入任务已停止");
        jobs.importBatch(id, buffer.size(), () -> handler.write(buffer, strategy)).forEach(errors::append);
        rows += buffer.size();
        buffer.clear();
    }
}
