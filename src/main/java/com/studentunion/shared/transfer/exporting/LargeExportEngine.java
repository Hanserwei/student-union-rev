package com.studentunion.shared.transfer.exporting;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.shared.export.ExportFormat;
import com.studentunion.shared.export.ExportProperties;
import com.studentunion.shared.export.writer.ExportWriter;
import com.studentunion.shared.transfer.ExportProjection;
import com.studentunion.shared.transfer.ExportReadStrategy;
import com.studentunion.shared.transfer.TransferProperties;
import com.studentunion.shared.transfer.TransferRegistry;
import com.studentunion.shared.transfer.job.TransferExecutionService;
import com.studentunion.shared.transfer.job.TransferJobReader;
import com.studentunion.shared.transfer.job.TransferParameters;
import com.studentunion.shared.transfer.job.TransferTask;

/** 两种读取方式共享排序、时间范围、列序和节点一编码器，文件生成与下载使用不同的连接生命周期。 */
@Component
public final class LargeExportEngine {
    private final DataSource dataSource;
    private final TransferRegistry datasets;
    private final TransferProperties config;
    private final ExportProperties sheets;
    private final TransferExecutionService jobs;
    private final TransferJobReader reader;

    LargeExportEngine(DataSource dataSource, TransferRegistry datasets, TransferProperties config,
            ExportProperties sheets, TransferExecutionService jobs, TransferJobReader reader) {
        this.dataSource = dataSource;
        this.datasets = datasets;
        this.config = config;
        this.sheets = sheets;
        this.jobs = jobs;
        this.reader = reader;
    }

    /** 将指定投影写入全新的受管文件，返回完整输出的数据行数。 */
    public long write(TransferTask task, Path result) throws IOException, SQLException {
        ExportProjection projection = datasets.exporter(task.dataset()).projection();
        var progress = new ExportProgress(task.id(), config, jobs, reader);
        progress.checkpoint();
        try (OutputStream out = Files.newOutputStream(result, StandardOpenOption.CREATE_NEW)) {
            if (task.params().readStrategy() == ExportReadStrategy.CURSOR) {
                cursor(task, projection, out, progress);
            } else {
                keyset(task, projection, out, progress);
            }
        }
        return progress.count();
    }

    /** PostgreSQL 仅在关闭自动提交时打开服务端游标。独立连接不参与任务状态的短写事务。 */
    private void cursor(TransferTask task, ExportProjection projection, OutputStream out, ExportProgress progress)
            throws SQLException, IOException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setReadOnly(true);
            connection.setAutoCommit(false);
            try (PreparedStatement query = prepare(connection, projection, task.params(), null, false);
                    ResultSet rows = query.executeQuery();
                    ExportWriter writer = writer(TransferExportFormats.asExport(task.format()), out, headers(rows))) {
                int width = rows.getMetaData().getColumnCount();
                while (rows.next()) {
                    writer.writeRow(cells(rows, width));
                    progress.rowWritten();
                    if (progress.count() % config.fetchSize() == 0)
                        progress.checkpoint();
                }
            } finally {
                // 只读事务无需提交，即使取消或编码失败也在还给池之前显式关闭快照。
                connection.rollback();
            }
        }
    }

    /** Keyset 每次只保留一页，先释放连接再写工作簿；并发提交的数据遵循逐页 READ COMMITTED 语义。 */
    private void keyset(TransferTask task, ExportProjection projection, OutputStream out, ExportProgress progress)
            throws SQLException, IOException {
        Page page = page(projection, task.params(), null);
        try (ExportWriter writer = writer(TransferExportFormats.asExport(task.format()), out, page.headers())) {
            while (true) {
                for (Object[] row : page.rows()) {
                    writer.writeRow(row);
                    progress.rowWritten();
                }
                if (page.rows().size() < config.fetchSize())
                    return;
                progress.checkpoint();
                page = page(projection, task.params(), page.last());
            }
        }
    }

    private Page page(ExportProjection projection, TransferParameters params, @Nullable Position last)
            throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement query = prepare(connection, projection, params, last, true);
                ResultSet rows = query.executeQuery()) {
            String[] headers = headers(rows);
            List<@Nullable Object[]> values = new ArrayList<>(config.fetchSize());
            int time = rows.findColumn(projection.timeColumn()) - 1;
            int id = rows.findColumn(projection.idColumn()) - 1;
            while (rows.next())
                values.add(cells(rows, headers.length));
            if (!values.isEmpty()) {
                Object[] tail = values.getLast();
                last = new Position((Timestamp) tail[time], (UUID) tail[id]);
            }
            return new Page(headers, values, last);
        }
    }

    private PreparedStatement prepare(Connection connection, ExportProjection projection, TransferParameters params,
            @Nullable Position after, boolean paged) throws SQLException {
        String time = projection.timeColumn();
        String id = projection.idColumn();
        // 只有注册的 SPI 可以提供投影片段和列名；所有范围、续读位置与页长均绑定为参数。
        String sql = "SELECT * FROM (" + projection.select() + ") source WHERE true"
                + (params.from() == null ? "" : " AND " + time + " >= ?")
                + (params.to() == null ? "" : " AND " + time + " < ?")
                + (after == null ? "" : " AND (" + time + ", " + id + ") < (?, ?)")
                + " ORDER BY " + time + " DESC, " + id + " DESC" + (paged ? " LIMIT ?" : "");
        PreparedStatement statement = connection.prepareStatement(sql);
        int index = 0;
        if (params.from() != null)
            statement.setTimestamp(++index, Timestamp.from(params.from()));
        if (params.to() != null)
            statement.setTimestamp(++index, Timestamp.from(params.to()));
        if (after != null) {
            statement.setTimestamp(++index, after.time());
            statement.setObject(++index, after.id());
        }
        if (paged)
            statement.setInt(++index, config.fetchSize());
        statement.setFetchSize(config.fetchSize());
        return statement;
    }

    private ExportWriter writer(ExportFormat format, OutputStream out, String[] headers) throws IOException {
        return switch (format) {
            case CSV -> ExportWriter.csv(out, headers);
            case XLSX -> ExportWriter.xlsx(out, headers, sheets.maxRowsPerSheet());
        };
    }

    private static String[] headers(ResultSet rows) throws SQLException {
        ResultSetMetaData metadata = rows.getMetaData();
        String[] headers = new String[metadata.getColumnCount()];
        for (int i = 0; i < headers.length; i++)
            headers[i] = metadata.getColumnLabel(i + 1);
        return headers;
    }

    private static @Nullable Object[] cells(ResultSet rows, int width) throws SQLException {
        var cells = new @Nullable Object[width];
        for (int i = 0; i < width; i++)
            cells[i] = rows.getObject(i + 1);
        return cells;
    }

    /**
     * @param time 已输出末行的不可变排序时间
     * @param id 同时刻内的唯一排序键
     */
    private record Position(Timestamp time, UUID id) {}

    /**
     * @param headers 由 SQL 列标签推导的白名单表头
     * @param rows 连接归还前读出的至多一页标量
     * @param last 非空页的末行续读位置
     */
    private record Page(String[] headers, List<@Nullable Object[]> rows, @Nullable Position last) {}
}
