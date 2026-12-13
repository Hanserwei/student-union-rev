package com.studentunion.shared.transfer;

import java.util.Locale;

/** 任务附件格式。独立于同步导出的格式白名单，防止导入扩展改变下载契约。 */
public enum TransferFormat {
    /** UTF-8 表格。 */
    CSV,
    /** Excel 工作簿。 */
    XLSX,
    /** 结构化清单。 */
    JSON,
    /** 内含清单和相对路径文件的资料包。 */
    ZIP;

    /** 工作卷文件名和提交审计使用同一小写扩展名。 */
    public String extension() {
        return name().toLowerCase(Locale.ROOT);
    }
}
