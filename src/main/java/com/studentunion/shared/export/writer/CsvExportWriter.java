package com.studentunion.shared.export.writer;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import org.jspecify.annotations.Nullable;

/** 保留历史附件的 UTF-8 BOM、最小引号转义及 CRLF 行尾。 */
final class CsvExportWriter implements ExportWriter {
    private final BufferedWriter writer;

    CsvExportWriter(OutputStream output, String[] headers) throws IOException {
        writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        writer.write('\uFEFF');
        writeRow(headers);
    }

    @Override
    public void writeRow(@Nullable Object[] cells) throws IOException {
        for (int index = 0; index < cells.length; index++) {
            if (index > 0)
                writer.write(',');
            Object cell = ExportCellSanitizer.sanitize(cells[index]);
            String text = cell instanceof BigDecimal decimal ? decimal.toPlainString() : cell.toString();
            writer.write(quote(text));
        }
        writer.write("\r\n");
    }

    @Override
    public void close() throws IOException {
        writer.flush();
    }

    private static String quote(String text) {
        if (text.indexOf(',') >= 0 || text.indexOf('"') >= 0 || text.indexOf('\r') >= 0 || text.indexOf('\n') >= 0) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }
}
