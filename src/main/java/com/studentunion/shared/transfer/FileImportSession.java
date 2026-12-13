package com.studentunion.shared.transfer;

import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/** 结构化导入的最小执行契约。业务层不接触任务仓储、工作卷管理或 Excel 写入器。 */
public interface FileImportSession {
    /** 原件经数据集白名单核对后的格式。 */
    TransferFormat format();

    /** 文件提交者的认证标识，用于检查暂存资源的归属。 */
    UUID createdBy();

    /** 入队时已核对的覆盖参数，未指定时为空集合。 */
    Map<String, String> options();

    /** 业务和进度原子提交，取消优先时整体回滚。初始化批次允许行数为零。 */
    <T> T commit(int count, Supplier<T> work);

    /** 已回滚的行用独立事务计数，提交后再追加错误回执。 */
    void reject(ImportRejection rejection);
}
