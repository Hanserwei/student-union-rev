package com.studentunion.shared.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@DisplayName("公开外链的协议与主机")
class ExternalUrlTests {

    @Test
    @DisplayName("保留合法 HTTPS 链接的查询与片段")
    void acceptsHttps() {
        String link = "https://support.example.org:8443/help?q=hello%20world#list";
        assertThat(new ExternalUrl(link).value()).isEqualTo(link);
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://example.org", "javascript:alert(1)", "data:text/plain,test",
            "//example.org/relative", "https:/missing", "https://", "https://user@example.org/path",
            "https://example.org:99999", "https://example.org:", "https://bad host.example"})
    @DisplayName("拒绝非 HTTPS、模糊主机、隐藏凭据与非法端口")
    void rejectsInvalidUrl(String value) {
        assertThatIllegalArgumentException().isThrownBy(() -> new ExternalUrl(value));
    }
}
