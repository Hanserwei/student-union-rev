package com.studentunion.shared.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** 服务端签发的不透明随机凭据。数据库仅保存 SHA-256 指纹，原始令牌仅交付持有人。 */
public final class OpaqueTokens {

    private static final SecureRandom RANDOM = new SecureRandom();

    private OpaqueTokens() {
    }

    /** 从 32 字节安全随机数生成适合 Cookie 和 JSON 传输的不带填充 Base64URL 令牌。 */
    public static String generate() {
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    /** 将原始高熵令牌的 UTF-8 字节转换为可索引的小写 SHA-256 指纹。 */
    public static String hash(String raw) {
        return sha256(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** 对原始字节计算小写 SHA-256 十六进制摘要。 */
    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("JVM 缺少 SHA-256 实现", exception);
        }
    }
}
