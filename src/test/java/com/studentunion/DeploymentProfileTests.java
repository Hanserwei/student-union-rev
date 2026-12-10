package com.studentunion;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.server.autoconfigure.ForwardedHeaderStrategy;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.util.PlaceholderResolutionException;

import com.studentunion.identity.application.session.IdentitySessionProperties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("部署配置与开发 Profile 隔离")
class DeploymentProfileTests {
    // 隔离宿主机 DB_* 等环境变量，确保此处验证随项目发布的 YAML 与生产配置缺失时的行为。
    private final ApplicationContextRunner settings = new ApplicationContextRunner(() -> {
        var context = new AnnotationConfigApplicationContext();
        context.setEnvironment(new MockEnvironment());
        return context;
    }).withInitializer(new ConfigDataApplicationContextInitializer());

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"dev | true", "default | false", "prod | false",
            "dev,prod | false", "prod,dev | false"})
    @DisplayName("Springdoc 的文档与 UI 只在开发环境同时启用")
    void springdocVisibility(String profiles, boolean enabled) {
        settings.withPropertyValues("spring.profiles.active=" + profiles).run(context -> {
            Binder binder = Binder.get(context.getEnvironment());
            SpringDocConfigProperties docs = binder.bindOrCreate("springdoc", SpringDocConfigProperties.class);
            SwaggerUiConfigProperties ui = binder.bindOrCreate("springdoc.swagger-ui", SwaggerUiConfigProperties.class);

            assertThat(docs.getApiDocs().isEnabled()).isEqualTo(enabled);
            assertThat(ui.isEnabled()).isEqualTo(enabled);
        });
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"dev | false", "default | true", "prod | true",
            "dev,prod | true", "prod,dev | true"})
    @DisplayName("仅纯开发环境允许通过 HTTP 发送会话 Cookie")
    void secureCookie(String profiles, boolean secure) {
        settings.withPropertyValues("spring.profiles.active=" + profiles).run(context -> {
            IdentitySessionProperties session = Binder.get(context.getEnvironment())
                    .bindOrCreate("app.identity.session", IdentitySessionProperties.class);

            assertThat(session.secure()).isEqualTo(secure);
        });
    }

    @Test
    @DisplayName("独立开发环境可使用仓库的本地数据库默认值")
    void developmentDataSource() {
        settings.withPropertyValues("spring.profiles.active=dev").run(context -> {
            DataSourceProperties dataSource = Binder.get(context.getEnvironment())
                    .bindOrCreate("spring.datasource", DataSourceProperties.class);

            assertThat(dataSource.getUrl()).isEqualTo("jdbc:postgresql://localhost:5432/student_union");
            assertThat(dataSource.getUsername()).isEqualTo("student_union");
            assertThat(dataSource.getPassword()).isNotBlank();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"prod", "dev,prod", "prod,dev", "perf,prod", "prod,perf"})
    @DisplayName("生产配置在任一 Profile 顺序下均要求部署方显式提供数据库连接")
    void requiresProductionDatabase(String profiles) {
        settings.withPropertyValues("spring.profiles.active=" + profiles).run(context -> {
            Environment environment = context.getEnvironment();

            assertMissingSetting(environment, "spring.datasource.url", "DB_URL");
            assertMissingSetting(environment, "spring.datasource.username", "DB_USERNAME");
            assertMissingSetting(environment, "spring.datasource.password", "DB_PASSWORD");
        });
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"perf | health,info,metrics", "default | health,info",
            "prod | health,info", "prod,perf | health,info", "perf,prod | health,info"})
    @DisplayName("指标仅在独立压测部署中暴露")
    void metricsExposure(String profiles, String endpoints) {
        settings.withPropertyValues("spring.profiles.active=" + profiles)
                .run(context -> assertThat(
                        context.getEnvironment().getRequiredProperty("management.endpoints.web.exposure.include"))
                        .isEqualTo(endpoints));
    }

    private static void assertMissingSetting(Environment environment, String property, String expectedVariable) {
        assertThatThrownBy(() -> environment.getRequiredProperty(property))
                .isInstanceOf(PlaceholderResolutionException.class).hasMessageContaining(expectedVariable);
    }

    @Test
    @DisplayName("默认忽略客户端转发头")
    void ignoreForwardedHeaders() {
        settings.run(context -> {
            ServerProperties server = Binder.get(context.getEnvironment()).bindOrCreate("server",
                    ServerProperties.class);
            assertThat(server.getRequest().getHeader().getForwarded().getStrategy())
                    .isEqualTo(ForwardedHeaderStrategy.NONE);
        });
    }

    @Test
    @DisplayName("可信反代的部署示例可绑定为 Web 服务器原生转发头策略")
    void nativeForwardedHeaders() {
        settings.withPropertyValues("server.request.header.forwarded.strategy=web-server").run(context -> {
            ServerProperties server = Binder.get(context.getEnvironment()).bindOrCreate("server",
                    ServerProperties.class);
            assertThat(server.getRequest().getHeader().getForwarded().getStrategy())
                    .isEqualTo(ForwardedHeaderStrategy.WEB_SERVER);
        });
    }
}
