package com.studentunion.shared.export;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.Locale;
import java.util.function.IntFunction;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.export.writer.ExportWriter;

/** 在一次读快照内确定榜单状态并分批拉取白名单列，数据库游标的生命周期限于文件生成。 */
@Service
class ExportSnapshot {
    private final ExportProperties properties;

    ExportSnapshot(ExportProperties properties) {
        this.properties = properties;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    int write(OutputStream output, ExportFormat format, IntFunction<JdbcClient.StatementSpec> query)
            throws IOException {
        int limit = properties.syncMaxRows() + 1;
        try {
            return query.apply(limit).withMaxRows(limit).withFetchSize(256)
                    .query((ResultSetExtractor<Integer>) rows -> encode(rows, output, format));
        } catch (UncheckedIOException failure) {
            throw failure.getCause();
        }
    }

    /** 表头取自显式投影的 SQL 列别名，取值按同一列序，避免表头与内容错位。 */
    private int encode(ResultSet rows, OutputStream output, ExportFormat format) throws SQLException {
        ResultSetMetaData metadata = rows.getMetaData();
        int width = metadata.getColumnCount();
        String[] headers = new String[width];
        for (int i = 0; i < width; i++) {
            headers[i] = metadata.getColumnLabel(i + 1);
        }
        try (ExportWriter writer = switch (format) {
            case CSV -> ExportWriter.csv(output, headers);
            case XLSX -> ExportWriter.xlsx(output, headers, properties.maxRowsPerSheet());
        }) {
            var cells = new @Nullable Object[width];
            int count = 0;
            while (rows.next()) {
                if (count == properties.syncMaxRows()) {
                    throw new BusinessException(String.format(Locale.ROOT,
                            "单次同步导出最多 %,d 行，请缩小筛选范围或改用异步导出任务", count));
                }
                for (int i = 0; i < width; i++) {
                    cells[i] = rows.getObject(i + 1);
                }
                writer.writeRow(cells);
                count++;
            }
            return count;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
