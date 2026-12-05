package com.studentunion.media.infrastructure.publicstorage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.studentunion.media.PublicObjectStorage;
import com.studentunion.media.web.publicmedia.LocalPublicMediaController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("公开存储部署选择")
class PublicStorageConfigurationTests {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PublicStorageAutoConfiguration.class));

    @Test
    @DisplayName("无外部适配器时本地写入与本站读取一起装配")
    void localDefault() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(PublicObjectStorage.class);
            assertThat(context).hasSingleBean(LocalPublicMediaController.class);
        });
    }

    @Test
    @DisplayName("外部 Bean 优先并关闭本站读路由")
    void customWins() {
        var provider = mock(PublicObjectStorage.class);
        runner.withBean(PublicObjectStorage.class, () -> provider)
                .withPropertyValues("app.media.public-storage.provider=r2").run(context -> {
                    assertThat(context.getBean(PublicObjectStorage.class)).isSameAs(provider);
                    assertThat(context).doesNotHaveBean(LocalPublicMediaController.class);
                });
    }

    @Test
    @DisplayName("错误的厂商配置不能悄悄切回本地")
    void unsupportedProvider() {
        runner.withPropertyValues("app.media.public-storage.provider=oss").run(context ->
                assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("即使已注册云适配器生产环境也必须显式配置基址")
    void prodRequiresBase() {
        runner.withBean(PublicObjectStorage.class, () -> mock(PublicObjectStorage.class))
                .withPropertyValues("spring.profiles.active=prod").run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://example.com", "https://user:password@example.com", "/uploads",
            "https://cdn.example/key?signature=abc", "https://cdn.example/uploads#fragment",
            "https://cdn.example/public/%2e%2E/elsewhere"})
    @DisplayName("非法基址在配置绑定时阻止启动")
    void rejectsUnsafeBase(String baseUrl) {
        runner.withPropertyValues("app.media.public-storage.public-base-url=" + baseUrl)
                .run(context -> assertThat(context).hasFailed());
    }
}
