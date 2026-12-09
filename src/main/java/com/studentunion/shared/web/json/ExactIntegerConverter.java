package com.studentunion.shared.web.json;

import java.math.BigDecimal;

import tools.jackson.databind.util.StdConverter;

/** 采样数和累计任务进度须精确表示为整数，防止 Jackson 向零截断后匹配其他目标或写入不同数值。 */
public final class ExactIntegerConverter extends StdConverter<BigDecimal, Integer> {
    /** @throws ArithmeticException 数值含非零小数部分或超出 Integer 的范围 */
    @Override
    public Integer convert(BigDecimal value) {
        return value.intValueExact();
    }
}
