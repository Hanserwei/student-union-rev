package com.studentunion.media.infrastructure.r2;

import java.net.URI;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 默认管辖区 R2 Bucket 的连接配置。账户 ID 决定签名请求目的地，密钥仅交给 SDK 凭据提供器。
 *
 * @param accountId Cloudflare 的 32 位十六进制账户 ID
 * @param bucket 专供 PUBLIC 素材的 Bucket 名称
 * @param accessKeyId 对象读写凭据的标识
 * @param secretAccessKey 对象读写凭据的签名密钥
 */
record R2StorageProperties(@DefaultValue("") String accountId, @DefaultValue("") String bucket,
        @DefaultValue("") String accessKeyId, @DefaultValue("") String secretAccessKey) {
    static final String API_DOMAIN = "r2.cloudflarestorage.com";
    private static final Pattern ACCOUNT = Pattern.compile("[0-9a-fA-F]{32}");
    private static final Pattern BUCKET = Pattern.compile("[a-z0-9][a-z0-9-]{1,61}[a-z0-9]");

    R2StorageProperties {
        if (!ACCOUNT.matcher(accountId).matches()) {
            throw new IllegalArgumentException("app.media.public-storage.r2.account-id 必须是 32 位十六进制账户 ID");
        }
        if (!BUCKET.matcher(bucket).matches()) {
            throw new IllegalArgumentException("app.media.public-storage.r2.bucket 必须是合法的 R2 Bucket 名称");
        }
        if (accessKeyId.isBlank() || secretAccessKey.isBlank()) {
            throw new IllegalArgumentException("R2 必须配置 access-key-id 和 secret-access-key");
        }
    }

    /** 从已核验的账户标识构造 HTTPS 签名端点，避免将凭据发送至公开分发域名。 */
    URI endpoint() {
        return URI.create("https://" + accountId + "." + API_DOMAIN);
    }

    /** 配置诊断中仅保留类型，避免 record 默认输出凭据。 */
    @Override
    public String toString() {
        return "R2StorageProperties[redacted]";
    }
}
