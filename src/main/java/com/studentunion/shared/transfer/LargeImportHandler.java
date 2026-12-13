package com.studentunion.shared.transfer;

import java.util.List;
import java.util.Set;

/** 业务模块注册的批量写入策略。任务中心在单个短事务内提交有效数据及该批进度。 */
public non-sealed interface LargeImportHandler extends ImportDataset {
    /** 表格策略只接受支持逐表核对列名的两种输入。 */
    @Override
    default Set<TransferFormat> formats() { return Set.of(TransferFormat.CSV, TransferFormat.XLSX); }

    /** 每张表首行须与此列序匹配，用于防止错列入库。 */
    List<String> headers();

    /** 返回本批被拒绝的原始行及可公开原因。基础设施故障须抛出，回滚整批。 */
    List<ImportRejection> write(List<ImportRow> rows, ImportWriteStrategy strategy);
}
