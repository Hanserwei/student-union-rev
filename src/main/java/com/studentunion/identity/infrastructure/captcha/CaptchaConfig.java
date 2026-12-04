package com.studentunion.identity.infrastructure.captcha;

import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.studentunion.identity.application.auth.HumanVerificationPort;
import com.studentunion.identity.application.auth.RegistrationChallenge;

/** Turnstile 的前后端配置共用同一个开关，部署缺少凭据时阻止带有无效挑战的注册页上线。 */
@Configuration(proxyBeanMethods = false)
class CaptchaConfig {
    @Bean
    RegistrationChallenge registrationChallenge(@Value("${app.identity.captcha.enabled:false}") boolean enabled,
            @Value("${app.identity.captcha.site-key:}") String siteKey,
            @Value("${app.identity.captcha.china-endpoint:false}") boolean chinaEndpoint) {
        if (enabled && siteKey.isBlank()) {
            throw new IllegalStateException("启用注册验证需要配置公开 site-key");
        }
        return enabled ? new RegistrationChallenge(true, siteKey, RegistrationChallenge.ACTION, chinaEndpoint)
                : new RegistrationChallenge(false, null, null, false);
    }

    @Bean
    @ConditionalOnMissingBean(HumanVerificationPort.class)
    HumanVerificationPort humanVerification(RegistrationChallenge challenge,
            @Value("${app.identity.captcha.secret-key:}") String secretKey) {
        if (!challenge.enabled()) {
            return (token, ip) -> {};
        }
        if (secretKey.isBlank()) {
            throw new IllegalStateException("启用注册验证需要配置私有 secret-key");
        }
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(5));
        // 固定受信任的供应商域名；不向用户可控地址发送站点密钥。
        String endpoint = challenge.chinaEndpoint() ? "https://challenges.cloudflare-cn.com" : "https://challenges.cloudflare.com";
        return new TurnstileVerifier(RestClient.builder().requestFactory(factory).baseUrl(endpoint).build(), secretKey);
    }
}
