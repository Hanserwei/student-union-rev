package com.studentunion.shared.export.writer;

import java.sql.Timestamp;
import java.time.OffsetDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@DisplayName("两种导出格式共用的单元格白名单")
class ExportCellSanitizerTests {
    @ParameterizedTest
    @ValueSource(strings = {"=SUM(1,2)", "+1", "-1", "@名称", "\t公式", "\r公式", "\n公式"})
    @DisplayName("七种危险前缀都在原文前加单引号")
    void escapesText(String input) {
        assertThat(ExportCellSanitizer.sanitize(input)).isEqualTo("'" + input);
    }

    @Test
    @DisplayName("负数列仍为可计算的数字")
    void preservesNumber() {
        assertThat(ExportCellSanitizer.sanitize(-1L)).isEqualTo(-1L);
    }

    @Test
    @DisplayName("带偏移的数据库时刻按同一 UTC 瞬间输出")
    void normalizesTimestamp() {
        Timestamp time = Timestamp.from(OffsetDateTime.parse("2026-04-01T08:00:00.123456+08:00").toInstant());

        assertThat(ExportCellSanitizer.sanitize(time)).isEqualTo("2026-04-01T00:00:00.123456Z");
    }

    @Test
    @DisplayName("非白名单数据库类型不能借由 toString 进入附件")
    void rejectsUnknownType() {
        assertThatIllegalArgumentException().isThrownBy(() -> ExportCellSanitizer.sanitize(new byte[]{42}));
    }
}
