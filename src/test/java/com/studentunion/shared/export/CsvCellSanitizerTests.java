package com.studentunion.shared.export;

import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("CSV 文本和数值的编码边界")
class CsvCellSanitizerTests {
    static Stream<Arguments> textCells() {
        return Stream.of(Arguments.of("=SUM(A1)", "'=SUM(A1)"), Arguments.of("+1", "'+1"),
                Arguments.of("-1", "'-1"), Arguments.of("@cmd", "'@cmd"), Arguments.of("\t公式", "'\t公式"),
                Arguments.of("\r公式", "\"'\r公式\""), Arguments.of("甲,乙", "\"甲,乙\""),
                Arguments.of("甲\"乙", "\"甲\"\"乙\""), Arguments.of("甲\r\n乙", "\"甲\r\n乙\""),
                Arguments.of("=求和(1,2)", "\"'=求和(1,2)\""), Arguments.of("中文", "中文"));
    }

    @ParameterizedTest
    @MethodSource("textCells")
    @DisplayName("危险文本加单引号，分隔符、双引号和换行按 RFC 4180 原样可还原")
    void escapesText(String input, String expected) {
        assertThat(CsvCellSanitizer.encode(input)).isEqualTo(expected);
    }

    @Test
    @DisplayName("负数列仍为可计算的数字")
    void preservesNumber() {
        assertThat(CsvCellSanitizer.encode(-1L)).isEqualTo("-1");
    }
}
