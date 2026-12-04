package com.studentunion.shared.security.cors;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import com.studentunion.shared.web.problem.ProblemResponses;

/** 为安全链提供具名的 CORS 过滤器，让预检先于身份校验并复用全站拒绝响应。 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ApiCorsProperties.class)
public class ApiCorsConfig {

    @Bean
    CorsFilter corsFilter(ApiCorsProperties properties, Environment environment, ProblemResponses problems) {
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/**", properties.configuration(environment.matchesProfiles("dev & !prod")));
        // 同源反代可能终止 TLS，Servlet 看到的内部源不同。空名单时只拒绝预检，
        // 普通请求沿用原认证与 CSRF，响应始终不授予跨域读取权限。
        var filter = new CorsFilter(request -> properties.allowedOrigins().isEmpty() && !CorsUtils.isPreFlightRequest(request)
                ? null : source.getCorsConfiguration(request));
        filter.setCorsProcessor(new ApiCorsProcessor(problems));
        return filter;
    }

    @Bean
    FilterRegistrationBean<CorsFilter> corsFilterRegistration(CorsFilter corsFilter) {
        // 过滤器仅由 Spring Security 排序执行，避免 Servlet 容器重复注册或提前处理请求。
        var registration = new FilterRegistrationBean<>(corsFilter);
        registration.setEnabled(false);
        return registration;
    }
}
