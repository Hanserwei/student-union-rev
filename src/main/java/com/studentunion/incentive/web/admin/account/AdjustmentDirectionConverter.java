package com.studentunion.incentive.web.admin.account;

import tools.jackson.databind.util.StdConverter;

import com.studentunion.incentive.domain.adjustment.AdjustmentDirection;

/** 只接受契约声明的收支方向名称，防止 JSON 数字按照枚举声明顺序选择收支方向。 */
final class AdjustmentDirectionConverter extends StdConverter<String, AdjustmentDirection> {
    /** @throws IllegalArgumentException 请求值未指定有效的收支方向名称 */
    @Override
    public AdjustmentDirection convert(String value) {
        return AdjustmentDirection.valueOf(value);
    }
}
