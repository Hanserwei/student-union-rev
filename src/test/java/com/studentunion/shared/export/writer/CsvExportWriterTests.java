package com.studentunion.shared.export.writer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("既有 CSV 附件的逐字节兼容性")
class CsvExportWriterTests {
    @Test
    @DisplayName("中文文件只在开头写入一次 UTF-8 BOM，表头与数据行以 CRLF 结束")
    void writesUtf8Bom() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (ExportWriter csv = ExportWriter.csv(bytes, new String[]{"名称", "时间"})) {
            csv.writeRow(new Object[]{"中文", null});
        }

        assertThat(bytes.toByteArray()).isEqualTo("\uFEFF名称,时间\r\n中文,\r\n".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("危险文本先净化再按 RFC 4180 转义，带符号数值保留精度")
    void quotesSanitizedText() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (ExportWriter csv = ExportWriter.csv(bytes, new String[]{"中文", "文本", "数字"})) {
            csv.writeRow(new Object[]{"=求和(1,2)", "甲\"乙\r\n丙", new BigDecimal("-1.00")});
            csv.writeRow(new Object[]{"\n公式", "\t公式", new BigDecimal("1E+4")});
        }

        assertThat(bytes.toString(StandardCharsets.UTF_8)).isEqualTo("\uFEFF中文,文本,数字\r\n"
                + "\"'=求和(1,2)\",\"甲\"\"乙\r\n丙\",-1.00\r\n\"'\n公式\",'\t公式,10000\r\n");
    }
}
