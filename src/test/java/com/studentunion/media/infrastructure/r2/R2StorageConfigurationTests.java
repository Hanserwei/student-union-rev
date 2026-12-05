package com.studentunion.media.infrastructure.r2;

import java.net.URI;
import java.util.Map;

import org.assertj.core.util.Throwables;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.services.s3.S3Client;

import com.studentunion.media.PublicObjectStorage;
import com.studentunion.media.infrastructure.publicstorage.PublicStorageAutoConfiguration;
import com.studentunion.media.web.publicmedia.LocalPublicMediaController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("R2 部署与内置适配器选择")
class R2StorageConfigurationTests {
    private static final String ROOT = "app.media.public-storage.";
    private static final String ACCOUNT = "0123456789abcdef0123456789abcdef";
    private static final Map<String, String> SETTINGS = Map.of("account-id", ACCOUNT, "bucket", "public-assets",
            "access-key-id", "test-key-id", "secret-access-key", "test-secret");
    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(PublicStorageAutoConfiguration.class, R2StorageAutoConfiguration.class));

    @Test
    @DisplayName("R2 以账号签名端点启动并取代本地写入与读取端点")
    void selectsR2() {
        configured().run(context -> {
            assertThat(context).hasSingleBean(PublicObjectStorage.class).hasSingleBean(R2PublicObjectStorage.class)
                    .doesNotHaveBean(LocalPublicMediaController.class);
            S3Client client = context.getBean(S3Client.class);
            assertThat(client.serviceClientConfiguration().region().id()).isEqualTo("auto");
            assertThat(client.serviceClientConfiguration().endpointOverride()).hasValue(
                    URI.create("https://" + ACCOUNT + ".r2.cloudflarestorage.com"));
        });
    }

    @Test
    @DisplayName("默认本地模式可忽略空凭据及留空的公开基址")
    void localNeedsNoR2Settings() {
        runner.withPropertyValues(ROOT + "public-base-url=", ROOT + "r2.account-id=invalid").run(context ->
                assertThat(context).hasSingleBean(PublicObjectStorage.class).hasSingleBean(LocalPublicMediaController.class)
                        .doesNotHaveBean(S3Client.class).doesNotHaveBean(R2StorageProperties.class));
    }

    @Test
    @DisplayName("部署方提供公开存储时，即使选定 R2 也无需内置签名凭据")
    void externalBeanTakesPrecedence() {
        var custom = mock(PublicObjectStorage.class);
        runner.withBean(PublicObjectStorage.class, () -> custom).withPropertyValues(ROOT + "provider=r2").run(context -> {
            assertThat(context.getBean(PublicObjectStorage.class)).isSameAs(custom);
            assertThat(context).doesNotHaveBean(S3Client.class).doesNotHaveBean(R2StorageProperties.class)
                    .doesNotHaveBean(LocalPublicMediaController.class);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"account-id", "bucket", "access-key-id", "secret-access-key"})
    @DisplayName("每个必填项在启动时校验，诊断不包含凭据值")
    void requiresR2Settings(String missing) {
        configured().withPropertyValues(ROOT + "r2." + missing + "=").run(context -> {
            assertThat(context).hasFailed();
            assertThat(Throwables.getStackTrace(context.getStartupFailure()))
                    .contains(missing).doesNotContain("test-key-id", "test-secret");
        });
    }

    @ParameterizedTest
    @CsvSource({"account-id,not-an-account", "bucket,-bad", "bucket,bad/name"})
    @DisplayName("拒绝错误账户 ID 和不符合 R2 命名约束的 Bucket")
    void rejectsInvalidDestination(String property, String value) {
        configured().withPropertyValues(ROOT + "r2." + property + "=" + value).run(context ->
                assertThat(context.getStartupFailure()).hasStackTraceContaining(property));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "https://" + ACCOUNT + ".r2.cloudflarestorage.com/bucket",
            "https://" + ACCOUNT + ".EU.R2.CLOUDFLARESTORAGE.COM."})
    @DisplayName("R2 在开发和生产均要求独立的公开读取基址")
    void requiresDeliveryDomain(String base) {
        configured().withPropertyValues(ROOT + "public-base-url=" + base).run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("配置对象的诊断文字隐藏凭据")
    void redactsCredentials() {
        configured().run(context -> assertThat(context.getBean(R2StorageProperties.class).toString())
                .doesNotContain("test-key-id", "test-secret"));
    }

    private ApplicationContextRunner configured() {
        String[] settings = SETTINGS.entrySet().stream()
                .map(entry -> ROOT + "r2." + entry.getKey() + "=" + entry.getValue()).toArray(String[]::new);
        return runner.withPropertyValues(ROOT + "provider=r2", ROOT + "public-base-url=https://media.example.org")
                .withPropertyValues(settings);
    }
}
