package com.studentunion.shared.domain;

import org.jspecify.annotations.Nullable;

/** 跨模块运营原因的长度和空白契约，按 Unicode 码点计数，保持各入口的业务错误描述独立。 */
public final class OperationReason {
    private OperationReason() {}

    /** 允许一至五百个码点，至少一个字符须为非空白且非空格。 */
    public static boolean valid(@Nullable String value) {
        return value != null && value.codePointCount(0, value.length()) <= 500
                && value.codePoints().anyMatch(c -> !Character.isWhitespace(c) && !Character.isSpaceChar(c));
    }
}
