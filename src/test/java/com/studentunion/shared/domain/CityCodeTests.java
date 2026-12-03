package com.studentunion.shared.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

@DisplayName("城市代码值对象")
class CityCodeTests {

    @ParameterizedTest
    @ValueSource(strings = {"c", "0", "cq01", "abcdefghijklmnop"})
    @DisplayName("保留边界内合法的小写 ASCII 字母及数字")
    void acceptsValidCode(String value) {
        assertThat(new CityCode(value).value()).isEqualTo(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "CD", "cq-01", "cq_01", " cq", "cq ", "深圳", "abcdefghijklmnopq"})
    @DisplayName("拒绝不符合长度或字符集约束的城市代码")
    void rejectsInvalidCode(String value) {
        assertThatIllegalArgumentException().isThrownBy(() -> new CityCode(value))
                .withMessageContaining("1 to 16 lowercase ASCII");
    }

    @Test
    @DisplayName("空值错误包含明确的城市代码诊断")
    void rejectsNullCode() {
        assertThatNullPointerException().isThrownBy(() -> new CityCode(null))
                .withMessage("City code must not be null");
    }
}
