package com.studentunion.shared.security;

import jakarta.servlet.DispatcherType;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.web.problem.ProblemResponses;

/**
 * Servlet 安全策略，集中声明公开路由、角色授权、方法级安全和认证接入边界。
 * 每次请求独立建立认证上下文，并保留面向浏览器 Cookie 认证的 CSRF 防护。
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, Environment environment, ProblemResponses problems,
            ObjectProvider<AuthPlaceholderSeam> authentication, AuthenticationTrustResolver trustResolver)
            throws Exception {
        ProblemAuthenticationEntryPoint entryPoint = new ProblemAuthenticationEntryPoint(problems);
        ProblemAccessDeniedHandler deniedHandler = new ProblemAccessDeniedHandler(problems);
        // 生产 Profile 与开发 Profile 同时启用时仍须屏蔽 API 文档。
        boolean dev = environment.matchesProfiles("dev & !prod");

        // SecurityContext 按请求验证并释放。浏览器会自动携带认证 Cookie，写请求必须校验 CSRF Token。
        // spa() 使用 CookieCsrfTokenRepository.withHttpOnlyFalse() 并支持 X-XSRF-TOKEN，
        // 使浏览器可回传 XSRF-TOKEN，同时避免 CSRF Token 依赖 HttpSession。
        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.spa())
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler));
        configureAuthorization(http, dev);

        @Nullable AuthPlaceholderSeam authenticator = authentication.getIfAvailable();
        if (authenticator != null) {
            // 在匿名主体建立前接入已验证的身份，同时保持 SecurityContextHolderFilter 管理的请求生命周期。
            http.addFilterBefore(new AuthPlaceholderFilter(authenticator, entryPoint, trustResolver),
                    AnonymousAuthenticationFilter.class);
        }
        return http.build();
    }

    private static void configureAuthorization(HttpSecurity http, boolean dev) {
        http.authorizeHttpRequests(requests -> {
            // ERROR 分派负责渲染原始请求的失败结果，应保留原有错误语义，避免再次触发鉴权。
            requests.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                    .requestMatchers("/api/v1/public/**", "/actuator/health", "/actuator/health/**",
                            "/actuator/info").permitAll();
            if (dev) {
                requests.requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs",
                        "/v3/api-docs/**").permitAll();
            }
            requests.requestMatchers("/api/v1/admin/**").hasRole(ActorRole.ADMIN.roleName())
                    .requestMatchers("/api/v1/review/**")
                    .hasAnyRole(ActorRole.REVIEWER.roleName(), ActorRole.ADMIN.roleName())
                    .requestMatchers("/api/v1/**").authenticated()
                    .anyRequest().denyAll();
        });
    }

    @Bean
    AuthenticationTrustResolver authenticationTrustResolver() {
        return new AuthenticationTrustResolverImpl();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
