package com.studentunion.shared.transfer.importing;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import com.studentunion.shared.transfer.FileImportSession;
import com.studentunion.shared.transfer.ImportRejection;
import com.studentunion.shared.transfer.TransferFormat;
import com.studentunion.shared.transfer.job.TransferExecutionService;
import com.studentunion.shared.transfer.job.TransferTask;

/** 每个文件一个会话，仅在工作线程内使用。进度与业务写入同事务，回执在提交成功后追加。 */
final class DefaultFileImportSession implements FileImportSession {
    private final TransferTask task;
    private final TransferExecutionService jobs;
    private final ImportErrorWorkbook errors;
    private long rows;

    DefaultFileImportSession(TransferTask task, TransferExecutionService jobs, ImportErrorWorkbook errors) {
        this.task = task;
        this.jobs = jobs;
        this.errors = errors;
    }

    /** 执行独立提交单元。大小为零时只做初始化，仍与取消并发互斥。 */
    @Override
    public <T> T commit(int count, Supplier<T> work) {
        T result = jobs.importUnit(task.id(), count, work);
        rows += count;
        return result;
    }

    /** 用独立事务登记已回滚的拒绝项，不让错误表包含未提交的业务数据。 */
    @Override
    public void reject(ImportRejection rejection) {
        jobs.importBatch(task.id(), 1, () -> List.of(rejection)).forEach(errors::append);
        rows++;
    }

    @Override
    public TransferFormat format() { return task.format(); }

    @Override
    public UUID createdBy() { return task.createdBy(); }

    @Override
    public Map<String, String> options() { return task.params().options(); }

    long rows() { return rows; }
}
