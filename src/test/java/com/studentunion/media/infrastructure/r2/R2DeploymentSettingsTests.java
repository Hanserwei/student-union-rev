package com.studentunion.media.infrastructure.r2;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.env.MockEnvironment;

import com.studentunion.media.application.publicmedia.PublicStorageProperties;
import com.studentunion.media.infrastructure.publicstorage.PublicStorageAutoConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("部署环境变量与 R2 配置模板")
class R2DeploymentSettingsTests {
    // 独立于宿主环境，验证随应用发布的 application.yml 可以直接绑定文档中的变量。
    private final ApplicationContextRunner deployment = new ApplicationContextRunner(() -> {
        var context = new AnnotationConfigApplicationContext();
        context.setEnvironment(new MockEnvironment());
        return context;
    }).withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(PublicStorageAutoConfiguration.class, R2StorageAutoConfiguration.class))
            .withPropertyValues("PUBLIC_STORAGE_PROVIDER=r2");

    @Test
    @DisplayName("只填部署手册的环境变量即可启动内置 R2")
    void startsWithDeploymentVariables() {
        deployment.withPropertyValues("PUBLIC_STORAGE_BASE_URL=https://cdn.example.org",
                        "R2_ACCOUNT_ID=0123456789abcdef0123456789abcdef", "R2_BUCKET=public-assets",
                        "R2_ACCESS_KEY_ID=test-id", "R2_SECRET_ACCESS_KEY=test-secret")
                .run(context -> {
                    assertThat(context).hasSingleBean(R2PublicObjectStorage.class);
                    assertThat(context.getBean(PublicStorageProperties.class).publicBaseUrl()).isEqualTo("https://cdn.example.org");
                    assertThat(context.getBean(R2StorageProperties.class).bucket()).isEqualTo("public-assets");
                });
    }

    @Test
    @DisplayName("只选 R2 且未提供账号和凭据时明确指出缺失的账户配置")
    void refusesUnconfiguredDeployment() {
        deployment.run(context -> assertThat(context.getStartupFailure())
                .hasStackTraceContaining("app.media.public-storage.r2.account-id"));
    }
}
