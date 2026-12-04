package com.studentunion.identity.application.telegram;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.shared.domain.ExternalUrl;
import com.studentunion.shared.error.BusinessException;

/** Telegram Login Widget 旧版协议验签器。签名覆盖原始字段值与字段名，身份来自已签名的数字 ID。 */
@Component
final class TelegramAuthVerifier {
    private static final Set<String> FIELDS = Set.of("id","auth_date","first_name","last_name","username","photo_url","hash");
    private final TelegramProperties properties;
    private final Clock clock;

    TelegramAuthVerifier(TelegramProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /** 仅当签名、签发时间、外部身份和展示资料均有效时返回可用于绑定的证明。 */
    VerifiedTelegram verify(Map<String, String> payload) {
        String secret = properties.botToken();
        if (secret == null || secret.isBlank()) {
            throw new BusinessException("Telegram 授权尚未配置");
        }
        String signature = payload.get("hash");
        if (signature == null || !signature.matches("[0-9a-fA-F]{64}") || !FIELDS.containsAll(payload.keySet())) {
            throw invalid();
        }
        // 换行是签名字段的分隔符，禁止将其作为值的一部分引入不同的字段边界。
        if (payload.values().stream().anyMatch(value -> value != null && (value.contains("\n") || value.contains("\r")))) {
            throw invalid();
        }
        String checkString = payload.entrySet().stream()
                .filter(e -> !e.getKey().equals("hash") && e.getValue() != null && !e.getValue().isEmpty())
                .sorted(Map.Entry.comparingByKey()).map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining("\n"));
        byte[] digest = sign(secret, checkString);
        // 固定长度的签名字节使用常量时间比较，避免根据匹配前缀推断 MAC。
        if (!MessageDigest.isEqual(digest, HexFormat.of().parseHex(signature))) {
            throw invalid();
        }
        Instant authDate = authDate(payload.get("auth_date"));
        return new VerifiedTelegram(profile(payload, authDate), HexFormat.of().formatHex(digest),
                authDate.plus(properties.authWindow()));
    }

    private Instant authDate(@Nullable String raw) {
        Instant now = clock.instant();
        try {
            long seconds = Long.parseLong(raw);
            if (seconds < now.minus(properties.authWindow()).getEpochSecond()
                    || seconds > now.plusSeconds(30).getEpochSecond()) {
                throw invalid();
            }
            return Instant.ofEpochSecond(seconds);
        } catch (NumberFormatException malformed) {
            throw invalid();
        }
    }

    private static TelegramProfile profile(Map<String, String> fields, Instant authDate) {
        String id = fields.get("id");
        String first = fields.get("first_name");
        if (id == null || !id.matches("[1-9][0-9]{0,19}") || first == null || first.isBlank()) {
            throw invalid();
        }
        String last = fields.get("last_name");
        String name = last == null || last.isBlank() ? first : first + " " + last;
        String avatar = fields.get("photo_url");
        try {
            return new TelegramProfile(id, fields.get("username"), name,
                    avatar == null || avatar.isEmpty() ? null : new ExternalUrl(avatar).value(), authDate);
        } catch (IllegalArgumentException unsafeAvatar) {
            throw invalid();
        }
    }

    private static byte[] sign(String token, String data) {
        try {
            byte[] key = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException unsupportedAlgorithm) {
            throw new IllegalStateException("缺少 HMAC-SHA256 算法", unsupportedAlgorithm);
        }
    }

    private static BusinessException invalid() {
        return new BusinessException("Telegram 授权无效或已过期");
    }
}
