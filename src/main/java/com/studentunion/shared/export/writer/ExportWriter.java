package com.studentunion.shared.export.writer;

import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;

import org.jspecify.annotations.Nullable;

/** 顺序接收白名单投影的数据行，关闭时完成文件编码并保留调用方的输出流。 */
public interface ExportWriter extends Closeable {
    /** XLSX 单表的物理行数上限，包含表头。 */
    int XLSX_MAX_ROWS = 1_048_576;

    /**
     * 创建带 UTF-8 BOM 的 CSV，空结果也保留传入的表头。
     * @throws IOException 写入 BOM 或表头失败
     */
    static ExportWriter csv(OutputStream output, String[] headers) throws IOException {
        return new CsvExportWriter(output, headers);
    }

    /**
     * 创建分批写入的 XLSX 工作簿，每张新表都重复同一组列名。
     * @param output 调用方持有的附件流
     * @param headers 按投影顺序排列的单层表头
     * @param maxRowsPerSheet 单表物理行数，含一行表头
     * @throws IllegalArgumentException 上限小于两行或超过 Excel 的单表容量
     */
    static ExportWriter xlsx(OutputStream output, String[] headers, int maxRowsPerSheet) {
        return new XlsxExportWriter(output, headers, maxRowsPerSheet);
    }

    /**
     * 按列序接收一行 JDBC 标量。返回后调用方可复用行数组。
     * @throws IllegalArgumentException 单元格类型未获准导出
     * @throws IOException 写入输出流失败
     */
    void writeRow(@Nullable Object[] cells) throws IOException;
}
