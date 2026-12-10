package com.studentunion.shared.export.writer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.fesod.sheet.ExcelReader;
import org.apache.fesod.sheet.FesodSheet;
import org.apache.fesod.sheet.enums.ReadDefaultReturnEnum;
import org.apache.fesod.sheet.read.metadata.ReadSheet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("通过 Fesod 回读流式工作簿")
class XlsxExportWriterTests {
    @Test
    @DisplayName("跨越两个千行批次后，尾批和复用的行数组仍按原顺序完整写出")
    void appendsMultipleBatches() throws IOException {
        byte[] file = numberedRows(2_001, 5_000);

        assertThat(column(file, "Sheet1")).containsExactlyElementsOf(Stream.concat(Stream.of("编号"),
                IntStream.rangeClosed(1, 2_001).mapToObj(Integer::toString)).toList());
    }

    @Test
    @DisplayName("三行容量包含表头，跨表时在每张表重建列名并接续数据")
    void splitsAtPhysicalRowLimit() throws IOException {
        byte[] file = numberedRows(5, 3);

        assertThat(sheetNames(file)).containsExactly("Sheet1", "Sheet2", "Sheet3");
        assertThat(column(file, "Sheet1")).containsExactly("编号", "1", "2");
        assertThat(column(file, "Sheet2")).containsExactly("编号", "3", "4");
        assertThat(column(file, "Sheet3")).containsExactly("编号", "5");
    }

    @Test
    @DisplayName("恰好满表时没有末尾空表")
    void doesNotOpenUnusedSheet() throws IOException {
        assertThat(sheetNames(numberedRows(4, 3))).containsExactly("Sheet1", "Sheet2");
    }

    @Test
    @DisplayName("没有数据时第一张表保留完整表头")
    void keepsEmptyResultHeader() throws IOException {
        assertThat(column(numberedRows(0, 3), "Sheet1")).containsExactly("编号");
    }

    @Test
    @DisplayName("公式前缀写为文字，小负数保留数值类型，超长整数没有舍入")
    void preservesCellTypes() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (ExportWriter writer = ExportWriter.xlsx(bytes, new String[]{"内容", "分值", "流水号"}, 50)) {
            writer.writeRow(new Object[]{"=求和(1,2)", -5, Long.MAX_VALUE});
        }

        List<Map<Integer, Object>> rows = FesodSheet.read(new ByteArrayInputStream(bytes.toByteArray()))
                .readDefaultReturn(ReadDefaultReturnEnum.ACTUAL_DATA).sheet().doReadSync();
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.get(0)).isEqualTo("'=求和(1,2)");
            assertThat(row.get(1)).isInstanceOfSatisfying(BigDecimal.class,
                    number -> assertThat(number).isEqualByComparingTo("-5"));
            assertThat(row.get(2)).isEqualTo(Long.toString(Long.MAX_VALUE));
        });
    }

    private static byte[] numberedRows(int count, int maxRowsPerSheet) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (ExportWriter writer = ExportWriter.xlsx(bytes, new String[]{"编号"}, maxRowsPerSheet)) {
            Object[] cells = {0};
            for (int index = 1; index <= count; index++) {
                cells[0] = index;
                writer.writeRow(cells);
            }
        }
        return bytes.toByteArray();
    }

    private static List<String> sheetNames(byte[] file) {
        try (ExcelReader reader = FesodSheet.read(new ByteArrayInputStream(file)).build()) {
            return reader.excelExecutor().sheetList().stream().map(ReadSheet::getSheetName).toList();
        }
    }

    private static List<String> column(byte[] file, String sheet) {
        List<Map<Integer, String>> rows = FesodSheet.read(new ByteArrayInputStream(file)).headRowNumber(0)
                .sheet(sheet).doReadSync();
        return rows.stream().map(row -> row.get(0)).toList();
    }
}
