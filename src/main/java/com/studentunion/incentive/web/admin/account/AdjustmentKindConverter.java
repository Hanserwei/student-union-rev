package com.studentunion.incentive.web.admin.account;

import tools.jackson.databind.util.StdConverter;

import com.studentunion.incentive.domain.adjustment.AdjustmentKind;

/** 只接受契约声明的账本名称，防止 JSON 数字按照枚举声明顺序选择账本。 */
final class AdjustmentKindConverter extends StdConverter<String, AdjustmentKind> {
    /** @throws IllegalArgumentException 请求值未指定有效的账本名称 */
    @Override
    public AdjustmentKind convert(String value) {
        return AdjustmentKind.valueOf(value);
    }
}
