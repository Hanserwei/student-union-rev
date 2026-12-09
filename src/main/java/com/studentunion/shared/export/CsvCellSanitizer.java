package com.studentunion.shared.export;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** 数据库数值按数值输出，文本先消除公式前缀，再按 RFC 4180 转义。 */
final class CsvCellSanitizer {
    private CsvCellSanitizer() {}

    static String encode(@Nullable Object value) {
        return switch (value) {
            case null -> "";
            case String text -> escape(text);
            case Timestamp timestamp -> timestamp.toInstant().toString();
            case Date date -> date.toLocalDate().toString();
            case Integer number -> number.toString();
            case Long number -> number.toString();
            case Short number -> number.toString();
            case BigDecimal number -> number.toPlainString();
            case Boolean flag -> flag.toString();
            case UUID id -> id.toString();
            default -> throw new IllegalArgumentException("CSV 列类型未获准导出");
        };
    }

    private static String escape(String text) {
        if (!text.isEmpty() && "=+-@\t\r\n".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        if (text.indexOf(',') >= 0 || text.indexOf('"') >= 0 || text.indexOf('\r') >= 0 || text.indexOf('\n') >= 0) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }
}
