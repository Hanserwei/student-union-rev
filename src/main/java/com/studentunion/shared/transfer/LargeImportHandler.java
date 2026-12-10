package com.studentunion.shared.transfer;

import java.util.List;

/** 业务模块注册的批量写入策略。任务中心在单个短事务内提交有效数据及该批进度。 */
public interface LargeImportHandler {
    /** 导入请求使用的稳定数据集标识。 */
    String dataset();

    /** 每张表首行须与此列序匹配，用于防止错列入库。 */
    List<String> headers();

    /** 返回本批被拒绝的原始行及可公开原因。基础设施故障须抛出，回滚整批。 */
    List<ImportRejection> write(List<ImportRow> rows, ImportWriteStrategy strategy);
}
