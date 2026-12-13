package com.studentunion.shared.transfer;

import java.util.List;
import java.util.Set;

/** 数据集只接受自身声明的文件格式，错误回执保留其选定的安全列。 */
public sealed interface ImportDataset permits LargeImportHandler, FileImportHandler {
    /** HTTP 路径和持久化任务共用的稳定标识。 */
    String dataset();

    /** 错误回执中可供定位输入的列名。 */
    List<String> headers();

    /** 提交时校验的上传格式白名单。 */
    Set<TransferFormat> formats();
}
