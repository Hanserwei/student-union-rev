package com.studentunion.identity.domain.account;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.shared.error.BusinessException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("注册、密码维护及引导账号的统一口令规则")
class PasswordPolicyTests {
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"abc123", "abcdefgh", "12345678"})
    @DisplayName("缺失、过短或缺少必需字符类别时拒绝")
    void rejectsWeak(String password) {
        assertThatThrownBy(() -> PasswordPolicy.requireStrong(password)).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("多字节口令在 72 个 UTF-8 字节处截断校验边界")
    void multibyteBoundary() {
        String boundary = "字".repeat(23) + "ab1";
        assertThatCode(() -> PasswordPolicy.requireStrong(boundary)).doesNotThrowAnyException();
        assertThatThrownBy(() -> PasswordPolicy.requireStrong(boundary + "a")).isInstanceOf(BusinessException.class);
    }
}
