package com.studentunion.identity.web.registration;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.handler.MappedInterceptor;

import com.studentunion.shared.web.problem.ProblemResponses;

/** 仅注册写入口消耗配额；登录和获取注册表单配置可以独立使用。 */
@Configuration(proxyBeanMethods = false)
public class RegistrationThrottleConfig {
    @Bean
    MappedInterceptor registrationThrottle(ProblemResponses problems,
            @Value("${app.identity.registration-rate-limit.max-attempts:10}") int limit,
            @Value("${app.identity.registration-rate-limit.window:PT10M}") Duration window,
            @Value("${app.identity.registration-rate-limit.max-addresses:10000}") int capacity) {
        var attempts = new RegistrationAttempts(System::nanoTime, limit, window, capacity);
        return new MappedInterceptor(new String[] {"/api/v1/public/auth/register"},
                new RegistrationThrottle(attempts, problems));
    }
}
