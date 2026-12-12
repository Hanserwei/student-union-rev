package com.studentunion.telegrambot.transport;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Telegram Webhook 共享密钥")
class WebhookSecretVerifierTests {
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Ab_1", "ab_1-", "Ab_1- ", "Ab_1-x", "Ab_1汉"})
    @DisplayName("缺失、大小写、长度和空白差异均不能通过")
    void rejectsMismatch(@Nullable String supplied) {
        assertThat(new WebhookSecretVerifier("Ab_1-").matches(supplied)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "has:colon", "中文"})
    @DisplayName("未配置或包含非法字符时即使内容相同也不接受")
    void rejectsInvalidConfig(String configured) {
        var verifier = new WebhookSecretVerifier(configured);

        assertThat(verifier.configured()).isFalse();
        assertThat(verifier.matches(configured)).isFalse();
    }

    @Test
    @DisplayName("完整匹配允许的 256 字符上界")
    void acceptsMaximum() {
        String secret = "Az_-".repeat(64);

        assertThat(new WebhookSecretVerifier(secret).matches(secret)).isTrue();
        assertThat(new WebhookSecretVerifier(secret + "b").configured()).isFalse();
    }
}
