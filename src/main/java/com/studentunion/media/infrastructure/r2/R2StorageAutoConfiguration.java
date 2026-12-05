package com.studentunion.media.infrastructure.r2;

import java.net.URI;
import java.time.Duration;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.awscore.retry.AwsRetryStrategy;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;

import com.studentunion.media.PublicObjectStorage;
import com.studentunion.media.application.publicmedia.PublicStorageProperties;
import com.studentunion.media.infrastructure.publicstorage.PublicStorageAutoConfiguration;

/** 显式选择 R2 时注册公开对象端口，部署方提供的端口优先于内置适配器。 */
@AutoConfiguration(before = PublicStorageAutoConfiguration.class)
@ConditionalOnProperty(prefix = "app.media.public-storage", name = "provider", havingValue = "r2")
@ConditionalOnMissingBean(PublicObjectStorage.class)
public final class R2StorageAutoConfiguration {

    @Bean
    R2StorageProperties r2StorageProperties(Environment environment) {
        // 仅在内置 R2 被选中时绑定必填凭据；全局配置扫描也不会提前构造它们。
        return Binder.get(environment).bindOrCreate("app.media.public-storage.r2", R2StorageProperties.class);
    }

    @Bean(destroyMethod = "close")
    S3Client r2PublicStorageClient(R2StorageProperties properties) {
        return clientBuilder(properties).build();
    }

    /** 已知长度的流直接发往 R2。禁用 AWS 分块签名及可选校验尾部，保留 TLS 和 SigV4。 */
    static S3ClientBuilder clientBuilder(R2StorageProperties properties) {
        return S3Client.builder()
                .endpointOverride(properties.endpoint())
                .region(Region.of("auto"))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(properties.accessKeyId(), properties.secretAccessKey())))
                .serviceConfiguration(s3 -> s3.pathStyleAccessEnabled(true).chunkedEncodingEnabled(false))
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .httpClientBuilder(UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(5))
                        .socketTimeout(Duration.ofSeconds(60)))
                // 条件写入提交后若响应丢失，重放同一键会把本次写入误判为冲突，且输入流仅供消费一次。
                .overrideConfiguration(config -> config.retryStrategy(AwsRetryStrategy.doNotRetry())
                        .apiCallTimeout(Duration.ofMinutes(2)));
    }

    @Bean
    R2PublicObjectStorage r2PublicObjectStorage(@Qualifier("r2PublicStorageClient") S3Client client,
            R2StorageProperties r2, PublicStorageProperties storage) {
        String base = storage.publicBaseUrl();
        if (base == null) {
            throw new IllegalArgumentException("R2 必须配置 app.media.public-storage.public-base-url");
        }
        String host = URI.create(base).getHost().toLowerCase(Locale.ROOT);
        if (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        if (host.equals(R2StorageProperties.API_DOMAIN) || host.endsWith("." + R2StorageProperties.API_DOMAIN)) {
            throw new IllegalArgumentException("R2 公开基址必须使用可匿名读取的域名，签名 API 端点需要身份凭据");
        }
        return new R2PublicObjectStorage(client, r2.bucket(), base);
    }
}
