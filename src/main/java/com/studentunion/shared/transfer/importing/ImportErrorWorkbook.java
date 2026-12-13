package com.studentunion.shared.transfer.importing;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.export.writer.ExportWriter;
import com.studentunion.shared.transfer.ImportRejection;

/** 首个拒绝行才创建回执，每个批次立即追加到可自动分表的流式工作簿。 */
final class ImportErrorWorkbook implements AutoCloseable {
    private final Path file;
    private final List<String> columns;
    private final int sheetSize;
    private @Nullable OutputStream output;
    private @Nullable ExportWriter writer;

    ImportErrorWorkbook(Path file, List<String> columns, int sheetSize) {
        this.file = file;
        this.columns = columns;
        this.sheetSize = sheetSize;
    }

    void append(ImportRejection rejection) {
        try {
            if (writer == null) {
                var headers = new ArrayList<>(List.of("工作表序号", "原行号"));
                headers.addAll(columns);
                headers.add("错误原因");
                output = Files.newOutputStream(file, StandardOpenOption.CREATE_NEW);
                writer = ExportWriter.xlsx(output, headers.toArray(String[]::new), sheetSize);
            }
            var cells = new ArrayList<Object>();
            cells.add(rejection.row().sheet());
            cells.add(rejection.row().number());
            for (int i = 0; i < columns.size(); i++) {
                String cell = rejection.row().cells().get(i);
                // 超长的错误输入也必须能生成 Excel 回执，为公式净化前缀预留空间。
                cells.add(cell.length() > 32000 ? cell.substring(0, 32000) : cell);
            }
            String reason = rejection.reason();
            cells.add(reason.length() > 32000 ? reason.substring(0, 32000) : reason);
            writer.writeRow(cells.toArray());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    @Override
    public void close() throws IOException {
        OutputStream stream = output;
        try (stream) {
            if (writer != null)
                writer.close();
        }
    }
}
