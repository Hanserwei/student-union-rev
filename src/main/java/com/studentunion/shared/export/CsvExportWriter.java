package com.studentunion.shared.export;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.error.BusinessException;

/** 带 UTF-8 BOM 的逐行编码器。表头不计入数据配额，空结果仍有完整表头。 */
final class CsvExportWriter {
    static final int MAX_EXPORT_ROWS = 10_000;

    private final BufferedWriter writer;
    private int count;

    CsvExportWriter(OutputStream output, String[] headers) throws IOException {
        writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        writer.write('\uFEFF');
        line(headers);
    }

    /** @throws BusinessException 出现第 10,001 条数据时拒绝整个文件 */
    void row(@Nullable Object[] cells) throws IOException {
        if (count == MAX_EXPORT_ROWS) {
            throw new BusinessException("单次导出最多 10,000 行，请缩小筛选范围");
        }
        line(cells);
        count++;
    }

    /** 刷出最后一行后返回数据行数，底层流仍由调用方管理。 */
    int finish() throws IOException {
        writer.flush();
        return count;
    }

    private void line(@Nullable Object[] cells) throws IOException {
        for (int index = 0; index < cells.length; index++) {
            if (index > 0) writer.write(',');
            writer.write(CsvCellSanitizer.encode(cells[index]));
        }
        writer.write("\r\n");
    }
}
