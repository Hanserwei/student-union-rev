package com.studentunion.telegrambot.transport;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/** 仅接受 Telegram 允许的密钥字符，未配置时不能将两个空值视为鉴权成功。 */
final class WebhookSecretVerifier {
    static final String HEADER = "X-Telegram-Bot-Api-Secret-Token";
    private static final Pattern VALID_SECRET = Pattern.compile("[a-zA-Z0-9_-]{1,256}");

    private final byte[] expected;

    WebhookSecretVerifier(String secret) {
        expected = VALID_SECRET.matcher(secret).matches() ? secret.getBytes(StandardCharsets.UTF_8) : new byte[0];
    }

    boolean configured() {
        return expected.length > 0;
    }

    /** 固定将服务端密钥作为首个参数，避免按第一个不相同的字符提前返回。 */
    boolean matches(@Nullable String supplied) {
        return configured() && supplied != null
                && MessageDigest.isEqual(expected, supplied.getBytes(StandardCharsets.UTF_8));
    }
}
