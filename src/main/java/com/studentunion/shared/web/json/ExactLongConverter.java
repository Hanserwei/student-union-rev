package com.studentunion.shared.web.json;

import java.math.BigDecimal;

import tools.jackson.databind.util.StdConverter;

/** 账号标识、已读版本和记账金额须精确表示为整数，防止 Jackson 向零截断后匹配其他目标或写入不同数值。 */
public final class ExactLongConverter extends StdConverter<BigDecimal, Long> {
    /** @throws ArithmeticException 数值含非零小数部分或超出 Long 的范围 */
    @Override
    public Long convert(BigDecimal value) {
        return value.longValueExact();
    }
}
