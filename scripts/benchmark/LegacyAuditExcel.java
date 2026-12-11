package benchmark;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** 对同一审计投影保留全量列表，再用非流式 POI 工作簿构建传统对照。 */
final class LegacyAuditExcel {
    private static final String[] HEADERS = {"id", "actor_user_id", "actor_roles", "module", "action",
            "target_type", "target_id", "city_code", "trace_id", "occurred_at_utc"};
    private static final String SQL = """
            SELECT id, actor_user_id, array_to_string(actor_roles, ',') AS actor_roles, module, action,
                   target_type, target_id, city_code, trace_id, occurred_at AS occurred_at_utc
            FROM admin_audit_log
            WHERE occurred_at >= timestamptz '2024-01-01 00:00:00+00'
              AND occurred_at < timestamptz '2025-01-01 00:00:00+00'
            ORDER BY occurred_at DESC, id DESC LIMIT ?
            """;
    private static String phase = "startup";
    private static int readRows;
    private static int builtRows;
    private static int serializedRows;
    private static int currentRow;
    private static byte[] emergency = new byte[1024 * 1024];

    static void main(String[] args) throws Throwable {
        if (args.length == 1 && args[0].equals("--self-test")) {
            selfTest();
            return;
        }
        Path output = Path.of(args[0]);
        Instant start = Instant.now();
        try {
            run(output, Integer.parseInt(args[1]), Integer.parseInt(args[2]), Integer.parseInt(args[3]));
        } catch (Throwable error) {
            // 释放预留空间，以保留真实异常栈和操作窗口。
            emergency = null;
            Instant end = Instant.now();
            try {
                writeWindow(output, start, end);
            } catch (Exception windowError) {
                error.addSuppressed(windowError);
            }
            System.err.println("failure=" + error.getClass().getSimpleName() + " phase=" + phase
                    + " current_row=" + currentRow + " read_rows=" + readRows + " built_rows=" + builtRows
                    + " serialized_rows=" + serializedRows);
            throw error;
        }
        writeWindow(output, start, Instant.now());
    }

    private static void writeWindow(Path output, Instant start, Instant end) throws Exception {
        Files.writeString(output.resolveSibling("window.json"),
                "{\"start\":\"" + start + "\",\"end\":\"" + end + "\"}\n");
    }

    private static void run(Path output, int requested, int port, int sheetRows) throws Exception {
        phase = "read";
        List<String[]> data = new ArrayList<>();
        // 从启动器的匿名管道读取，凭据不进入 JVM 参数或初始环境变量。
        String password = new String(System.in.readAllBytes(), StandardCharsets.UTF_8);
        try (Connection connection = DriverManager.getConnection(
                "jdbc:postgresql://127.0.0.1:" + port + "/student_union_perf", "student_union_perf", password)) {
            connection.setReadOnly(true);
            connection.setAutoCommit(false);
            try (PreparedStatement guard = connection.prepareStatement("""
                    SELECT current_database() = 'student_union_perf' AND current_user = 'student_union_perf'
                       AND current_setting('student_union.benchmark', true) = 'transfer-v1'
                    """); ResultSet identity = guard.executeQuery()) {
                if (!identity.next() || !identity.getBoolean(1))
                    throw new IllegalStateException("需要专属压测数据库");
            }
            try (PreparedStatement query = connection.prepareStatement(SQL)) {
                query.setFetchSize(2000);
                query.setInt(1, requested);
                try (ResultSet rows = query.executeQuery()) {
                    while (true) {
                        currentRow = readRows + 1;
                        if (!rows.next())
                            break;
                        String[] values = new String[HEADERS.length];
                        for (int i = 0; i < values.length - 1; i++)
                            values[i] = rows.getString(i + 1);
                        values[values.length - 1] = rows.getTimestamp(values.length).toInstant().toString();
                        data.add(values);
                        readRows++;
                        progress();
                    }
                }
            }
            connection.rollback();
        }
        if (readRows != requested)
            throw new IllegalStateException("审计行数不足: requested=" + requested + " read=" + readRows);
        phase = "build";
        currentRow = 0;
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            XSSFSheet sheet = newSheet(workbook);
            for (String[] values : data) {
                currentRow = builtRows + 1;
                int sheetRow = builtRows % (sheetRows - 1) + 1;
                if (sheetRow == 1 && builtRows > 0)
                    sheet = newSheet(workbook);
                var row = sheet.createRow(sheetRow);
                for (int i = 0; i < values.length; i++)
                    row.createCell(i).setCellValue(safeText(values[i]));
                builtRows++;
                progress();
            }
            phase = "serialize";
            currentRow = 0;
            report();
            try (OutputStream stream = Files.newOutputStream(output)) {
                workbook.write(stream);
            }
            serializedRows = builtRows;
        }
        phase = "complete";
        report();
    }

    private static XSSFSheet newSheet(XSSFWorkbook workbook) {
        XSSFSheet sheet = workbook.createSheet("Sheet" + (workbook.getNumberOfSheets() + 1));
        var header = sheet.createRow(0);
        for (int i = 0; i < HEADERS.length; i++)
            header.createCell(i).setCellValue(HEADERS[i]);
        return sheet;
    }

    private static String safeText(String value) {
        if (value == null)
            return "";
        return !value.isEmpty() && "=+-@\t\r\n".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
    }

    private static void progress() {
        if ((phase.equals("read") ? readRows : builtRows) % 10000 == 0)
            report();
    }

    private static void report() {
        System.out.println("phase=" + phase + " current_row=" + currentRow + " read_rows=" + readRows
                + " built_rows=" + builtRows + " serialized_rows=" + serializedRows);
        System.out.flush();
    }

    private static void selfTest() throws Exception {
        if (!safeText("=1").equals("'=1") || !safeText(null).equals("") || !safeText("abc").equals("abc"))
            throw new AssertionError("单元格转义错误");
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            XSSFSheet sheet = newSheet(workbook);
            sheet.createRow(1).createCell(0).setCellValue(safeText("=1"));
            if (sheet.getRow(0).getLastCellNum() != HEADERS.length
                    || !sheet.getRow(1).getCell(0).getStringCellValue().equals("'=1"))
                throw new AssertionError("工作簿构造错误");
        }
        System.out.println("self-test passed");
    }
}
