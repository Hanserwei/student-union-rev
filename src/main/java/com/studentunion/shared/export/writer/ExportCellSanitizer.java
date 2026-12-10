package com.studentunion.shared.export.writer;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** 两种附件共用 JDBC 标量白名单；原始文本与数据库负数须在丢失类型信息前区分。 */
final class ExportCellSanitizer {
    private ExportCellSanitizer() {}

    static Object sanitize(@Nullable Object value) {
        return switch (value) {
            case null -> "";
            case String text -> safeText(text);
            case Timestamp timestamp -> timestamp.toInstant().toString();
            case Date date -> date.toLocalDate().toString();
            case Integer number -> number;
            case Long number -> number;
            case Short number -> number;
            case BigDecimal number -> number;
            case Boolean flag -> flag;
            case UUID id -> id.toString();
            default -> throw new IllegalArgumentException("单元格类型未获准导出");
        };
    }

    static String safeText(String text) {
        if (!text.isEmpty() && "=+-@\t\r\n".indexOf(text.charAt(0)) >= 0) {
            return "'" + text;
        }
        return text;
    }
}
