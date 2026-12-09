package com.studentunion.shared.export;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.function.IntFunction;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 在一次读快照内确定榜单状态并分批拉取白名单列，数据库游标的生命周期限于文件生成。 */
@Service
class CsvExportSnapshot {
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    int write(OutputStream output, IntFunction<JdbcClient.StatementSpec> query) throws IOException {
        int limit = CsvExportWriter.MAX_EXPORT_ROWS + 1;
        try {
            return query.apply(limit).withMaxRows(limit).withFetchSize(256)
                    .query((ResultSetExtractor<Integer>) rows -> encode(rows, output));
        } catch (UncheckedIOException failure) {
            throw failure.getCause();
        }
    }

    /** 表头取自显式投影的 SQL 列别名，取值按同一列序，避免表头与内容错位。 */
    private static int encode(ResultSet rows, OutputStream output) throws SQLException {
        ResultSetMetaData metadata = rows.getMetaData();
        int width = metadata.getColumnCount();
        String[] headers = new String[width];
        for (int i = 0; i < width; i++) {
            headers[i] = metadata.getColumnLabel(i + 1);
        }
        try {
            var writer = new CsvExportWriter(output, headers);
            @Nullable Object[] cells = new @Nullable Object[width];
            while (rows.next()) {
                for (int i = 0; i < width; i++) {
                    cells[i] = rows.getObject(i + 1);
                }
                writer.row(cells);
            }
            return writer.finish();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
