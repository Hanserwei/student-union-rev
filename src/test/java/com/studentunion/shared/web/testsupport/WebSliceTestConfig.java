package com.studentunion.shared.web.testsupport;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Fallback;
import org.springframework.context.annotation.Import;

import com.studentunion.shared.security.RequestAuthenticator;
import com.studentunion.shared.security.SecurityConfig;
import com.studentunion.shared.web.city.CityContextProperties;
import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.problem.ProblemResponses;

/**
 * Web 切片共用的实际城市、安全与错误响应配置，固定时钟使时间字段可精确断言。
 */
@TestConfiguration(proxyBeanMethods = false)
@EnableConfigurationProperties(CityContextProperties.class)
@Import({CityContextResolver.class, ProblemResponses.class, SecurityConfig.class})
public class WebSliceTestConfig {

    /** 所有 Web 切片测试共用的确定性响应时间。 */
    public static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");

    /** 未装配会话服务的切片按匿名请求进入过滤链。会话切片注入真实认证实现。 */
    @Bean
    @Fallback
    RequestAuthenticator anonymousRequestAuthenticator() {
        return request -> Optional.empty();
    }

    @Bean
    Clock clock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }
}
