package com.studentunion.shared.web.testsupport;

import jakarta.validation.constraints.NotBlank;
import org.jspecify.annotations.Nullable;

/**
 * 测试用请求 DTO，保留可能为空的输入以验证 Bean Validation 拒绝非法载荷的行为。
 *
 * @param value 提交给校验端点的测试文本，缺失、空值或纯空白都应触发字段错误
 */
public record TestValidationPayload(@NotBlank @Nullable String value) {
}
