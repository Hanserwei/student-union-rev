package com.studentunion.identity.infrastructure.captcha;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.studentunion.identity.application.auth.RegistrationChallenge;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("注册挑战部署配置")
class CaptchaConfigTests {
    private final ApplicationContextRunner production = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(CaptchaConfig.class)
            .withPropertyValues("spring.profiles.active=prod");

    @Test
    @DisplayName("生产未提供任何验证码配置时启动失败")
    void prodRequiresSiteKey() {
        production.run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseMessage("启用注册验证需要配置公开 site-key"));
    }

    @Test
    @DisplayName("生产仅提供站点键时启动失败")
    void prodRequiresSecretKey() {
        production.withPropertyValues("app.identity.captcha.site-key=site").run(context ->
                assertThat(context.getStartupFailure()).hasRootCauseMessage("启用注册验证需要配置私有 secret-key"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("公开注册配置包含站点键、动作和所选区域")
    void publishesWidgetRegion(boolean china) {
        production.withPropertyValues("app.identity.captcha.site-key=site", "app.identity.captcha.secret-key=secret",
                "app.identity.captcha.china-endpoint=" + china).run(context ->
                assertThat(context.getBean(RegistrationChallenge.class))
                        .isEqualTo(new RegistrationChallenge(true, "site", "register", china)));
    }
}
