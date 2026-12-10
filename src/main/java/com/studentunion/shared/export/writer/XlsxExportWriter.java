package com.studentunion.shared.export.writer;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.apache.fesod.sheet.ExcelWriter;
import org.apache.fesod.sheet.FesodSheet;
import org.apache.fesod.sheet.write.metadata.WriteSheet;
import org.jspecify.annotations.Nullable;

/** 以有限大小的批次追加到流式工作簿，单表容量独立于调用方的总行数配额。 */
final class XlsxExportWriter implements ExportWriter {
    private static final int BATCH_SIZE = 1_000;

    private final ExcelWriter workbook;
    private final int dataRowsPerSheet;
    private final List<List<Object>> batch = new ArrayList<>(BATCH_SIZE);
    private int sheetIndex;
    private WriteSheet sheet = sheet(0);
    private int dataRows;

    XlsxExportWriter(OutputStream output, String[] headers, int maxRowsPerSheet) {
        if (maxRowsPerSheet < 2 || maxRowsPerSheet > XLSX_MAX_ROWS) {
            throw new IllegalArgumentException("单表容量须在 2 至 1,048,576 行之间，包含表头");
        }
        dataRowsPerSheet = maxRowsPerSheet - 1;
        List<List<String>> head = Arrays.stream(headers).map(ExportCellSanitizer::safeText).map(List::of).toList();
        workbook = FesodSheet.write(output).head(head).inMemory(false).autoCloseStream(false).build();
        // 即使游标为空，工作簿也应包含第一张表及其投影列名。
        workbook.write(List.of(), sheet);
    }

    @Override
    public void writeRow(@Nullable Object[] cells) {
        // 到达表尾时先刷完旧表，只有下一条真实数据才创建新表，恰好满表也不会多出空表。
        if (dataRows == dataRowsPerSheet) {
            sheet = sheet(++sheetIndex);
            dataRows = 0;
        }
        var row = new ArrayList<Object>(cells.length);
        for (Object cell : cells) {
            row.add(excelValue(ExportCellSanitizer.sanitize(cell)));
        }
        batch.add(row);
        dataRows++;
        if (batch.size() == BATCH_SIZE || dataRows == dataRowsPerSheet)
            flush();
    }

    @Override
    public void close() {
        try (workbook) {
            if (!batch.isEmpty()) {
                flush();
            }
        }
    }

    private void flush() {
        workbook.write(batch, sheet);
        batch.clear();
    }

    private static WriteSheet sheet(int index) {
        return FesodSheet.writerSheet(index, "Sheet" + (index + 1)).build();
    }

    private static Object excelValue(Object value) {
        return switch (value) {
            case Long integer -> excelNumber(BigDecimal.valueOf(integer));
            case BigDecimal decimal -> excelNumber(decimal);
            default -> value;
        };
    }

    /** 在 Excel 的 15 位有效数字和十进制指数范围内保留数值类型，其余以原精度文本保存。 */
    private static Object excelNumber(BigDecimal number) {
        long exponent = (long) number.precision() - number.scale() - 1;
        return number.precision() <= 15 && exponent >= -307 && exponent <= 307 ? number : number.toPlainString();
    }
}
