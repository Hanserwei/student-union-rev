package com.studentunion.identity.infrastructure;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.studentunion.identity.application.auth.HumanVerificationPort;
import com.studentunion.shared.error.BusinessException;

@Configuration(proxyBeanMethods = false)
class CaptchaConfig {
    @Bean
    @ConditionalOnMissingBean(HumanVerificationPort.class)
    HumanVerificationPort humanVerification(@Value("${app.identity.captcha.enabled:false}") boolean enabled) {
        // 供应商尚未配置时，启用验证码的部署拒绝注册，防止任意非空字符串被当作验证结果。
        return (token, ip) -> {
            if (enabled) {
                throw new BusinessException("注册人机验证服务尚未配置");
            }
        };
    }
}
