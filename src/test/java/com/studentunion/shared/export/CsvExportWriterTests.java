package com.studentunion.shared.export;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("CSV 文件编码与整份下载配额")
class CsvExportWriterTests {
    @Test
    @DisplayName("中文文件只在开头写入一次 UTF-8 BOM，表头与数据行以 CRLF 结束")
    void writesUtf8Bom() throws IOException {
        var bytes = new ByteArrayOutputStream();
        var csv = new CsvExportWriter(bytes, new String[]{"名称", "时间"});

        csv.row(new Object[]{"中文", null});
        assertThat(csv.finish()).isOne();
        assertThat(bytes.toByteArray()).isEqualTo("\uFEFF名称,时间\r\n中文,\r\n".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("表头以外允许恰好一万行，第 10001 行触发可公开的业务错误")
    void enforcesRowBudget() throws IOException {
        var csv = new CsvExportWriter(OutputStream.nullOutputStream(), new String[]{"数量"});
        Object[] row = {1};
        for (int i = 0; i < 10_000; i++) csv.row(row);

        assertThat(csv.finish()).isEqualTo(10_000);
        assertThatThrownBy(() -> csv.row(row)).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.code()).isEqualTo(ErrorCode.BUSINESS_ERROR)).hasMessageContaining("缩小筛选范围");
    }
}
