package com.studentunion.identity.persistence;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.jspecify.annotations.Nullable;

/** 为身份集成测试生成指定签发时刻、可选头像的有效 Telegram 回调。 */
final class SignedTelegramFixture {
    private SignedTelegramFixture() {}

    static Map<String, String> callback(String id, long issuedAt, @Nullable String photo) throws GeneralSecurityException {
        var fields = new TreeMap<>(Map.of("id", id, "first_name", "Demo", "auth_date", Long.toString(issuedAt)));
        if (photo != null) {
            fields.put("photo_url", photo);
        }
        String signed = fields.entrySet().stream().map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining("\n"));
        byte[] key = MessageDigest.getInstance("SHA-256").digest("integration-test-fixture".getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        fields.put("hash", HexFormat.of().formatHex(mac.doFinal(signed.getBytes(StandardCharsets.UTF_8))));
        return fields;
    }
}
