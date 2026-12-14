package com.studentunion.shared.transfer.exporting;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.export.ExportFormat;
import com.studentunion.shared.transfer.TransferFormat;

/** 在导出执行层转换附件格式，通用传输契约无需依赖同步导出及其审计实现。 */
public final class TransferExportFormats {
    private TransferExportFormats() {}

    /** 同步和异步导出共用格式白名单。新增表格格式须显式决定任务对应的附件格式。 */
    public static TransferFormat fromExport(ExportFormat format) {
        return switch (format) {
            case CSV -> TransferFormat.CSV;
            case XLSX -> TransferFormat.XLSX;
        };
    }

    /**
     * 生成和下载成品均在此核对格式，原始清单及资料包不作为导出附件。
     * @throws BusinessException 导入专用格式被用于导出
     */
    public static ExportFormat asExport(TransferFormat format) {
        return switch (format) {
            case CSV -> ExportFormat.CSV;
            case XLSX -> ExportFormat.XLSX;
            case JSON, ZIP -> throw new BusinessException("导出仅支持 CSV 或 XLSX");
        };
    }
}
