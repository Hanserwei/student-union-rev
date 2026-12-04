package com.studentunion.shared.security.cors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@DisplayName("跨域白名单必须是精确源")
class ApiCorsPropertiesTests {
    @ParameterizedTest
    @ValueSource(strings = {"*", "null", "https://*.example.org", "http://example.org:8080", "https://u@example.org",
            "https://example.org/path", "https://example.org?q=1", "https://example.org#x", "https://example.org:99999"})
    @DisplayName("拒绝通配符、无效协议、凭据以及非源地址")
    void rejectsInvalidOrigin(String origin) {
        assertThatIllegalArgumentException().isThrownBy(() -> ApiCorsProperties.validateOrigin(origin, true));
    }

    @Test
    @DisplayName("localhost 明文开发端口仅限纯开发环境")
    void localhost() {
        String origin = "http://localhost:5173";
        assertThatCode(() -> ApiCorsProperties.validateOrigin(origin, true)).doesNotThrowAnyException();
        assertThatIllegalArgumentException().isThrownBy(() -> ApiCorsProperties.validateOrigin(origin, false));
    }
}
