package com.studentunion.identity.application.telegram;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.shared.error.BusinessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Telegram Login Widget 签名与时窗")
class TelegramAuthVerifierTests {
    private static final Instant ISSUED = Instant.ofEpochSecond(1_800_000_000);
    // 预先生成的固定 HMAC 向量覆盖字段排序、数字字符串和换行分隔符。
    private static final Map<String, String> CALLBACK = Map.of("first_name", "Sample", "auth_date", "1800000000",
            "id", "34567", "hash", "28ca6264d11d529e4dd251fd5cf1b377c45f796c47e02e9516f0b21af615c1c3");

    @Test
    @DisplayName("有效签名保留已认证的数字主体")
    void verifies() {
        VerifiedTelegram proof = verifier(ISSUED).verify(CALLBACK);
        assertThat(proof.profile().externalUserId()).isEqualTo("34567");
    }

    @Test
    @DisplayName("篡改名称导致签名校验失败")
    void rejectsTampering() {
        Map<String, String> changed = new HashMap<>(CALLBACK);
        changed.put("first_name", "Other");

        assertThatThrownBy(() -> verifier(ISSUED).verify(changed)).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("超过五分钟的有效签名也会过期")
    void rejectsOldTimestamp() {
        assertThatThrownBy(() -> verifier(ISSUED.plusSeconds(301)).verify(CALLBACK)).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("超前超过容忍范围的时间戳不可用")
    void rejectsFutureTimestamp() {
        assertThatThrownBy(() -> verifier(ISSUED.minusSeconds(31)).verify(CALLBACK)).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("缺少配置的机器人密钥时拒绝授权")
    void requiresSecret() {
        var verifier = new TelegramAuthVerifier(new TelegramProperties(null, Duration.ofMinutes(5)), Clock.systemUTC());
        assertThatThrownBy(() -> verifier.verify(CALLBACK)).isInstanceOf(BusinessException.class).hasMessageContaining("配置");
    }

    @Test
    @DisplayName("即使签名正确也拒绝含换行的字段值")
    void rejectsAmbiguousDelimiter() {
        Map<String, String> fields = new HashMap<>(CALLBACK);
        fields.put("first_name", "First\nLast");
        fields.put("hash", "18769cd102d1352eec0f4eba9bd3d99311f1caafb4af17a3660e660d7f2b4490");
        assertThatThrownBy(() -> verifier(ISSUED).verify(fields)).isInstanceOf(BusinessException.class);
    }

    private static TelegramAuthVerifier verifier(Instant now) {
        return new TelegramAuthVerifier(new TelegramProperties("fixture-bot-token", Duration.ofMinutes(5)),
                Clock.fixed(now, ZoneOffset.UTC));
    }
}
