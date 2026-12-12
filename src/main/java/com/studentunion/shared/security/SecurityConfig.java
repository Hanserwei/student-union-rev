package com.studentunion.shared.security;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.IpAddressAuthorizationManager;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.security.cors.ApiCorsConfig;
import com.studentunion.shared.security.cors.CrossOriginCsrfFilter;
import com.studentunion.shared.web.IntegrationRoutes;
import com.studentunion.shared.web.problem.ProblemResponses;

/**
 * Servlet 安全策略，集中声明公开路由、角色授权、方法级安全和认证接入边界。
 * 每次请求独立建立认证上下文，并保留面向浏览器 Cookie 认证的 CSRF 防护。
 */
@Configuration(proxyBeanMethods = false)
@Import(ApiCorsConfig.class)
@EnableMethodSecurity
public class SecurityConfig {

    /** 共享缓存会向多个访客重用对象响应。优先匹配本站公开字节读取，避免会话查询和 CSRF Cookie 签发。 */
    @Bean
    @Order(1)
    SecurityFilterChain publicMediaReadChain(HttpSecurity http) throws Exception {
        var reads = new OrRequestMatcher(
                PathPatternRequestMatcher.pathPattern(HttpMethod.GET, PublicMediaUrl.LOCAL_ROUTE),
                PathPatternRequestMatcher.pathPattern(HttpMethod.HEAD, PublicMediaUrl.LOCAL_ROUTE));
        return http.securityMatcher(reads)
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .build();
    }

    /** 只隔离 Telegram 的 POST 投递。入口验证专用密钥，不恢复浏览器身份，也不签发 CSRF Cookie。 */
    @Bean
    @Order(2)
    SecurityFilterChain telegramWebhookChain(HttpSecurity http) throws Exception {
        return http
                .securityMatcher(
                        PathPatternRequestMatcher.pathPattern(HttpMethod.POST, IntegrationRoutes.TELEGRAM_WEBHOOK))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .build();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, Environment environment, ProblemResponses problems,
            RequestAuthenticator authenticator, AuthenticationTrustResolver trustResolver)
            throws Exception {
        ProblemAuthenticationEntryPoint entryPoint = new ProblemAuthenticationEntryPoint(problems);
        ProblemAccessDeniedHandler deniedHandler = new ProblemAccessDeniedHandler(problems, trustResolver);
        // SecurityContext 按请求验证并释放。浏览器会自动携带认证 Cookie，写请求必须校验 CSRF Token。
        // spa() 使用 CookieCsrfTokenRepository.withHttpOnlyFalse() 并支持 X-XSRF-TOKEN，
        // 使浏览器可回传 XSRF-TOKEN，同时避免 CSRF Token 依赖 HttpSession。
        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // 每次从既有 Cookie 恢复身份不代表重新登录。注册、登录和退出端点显式轮换 CSRF，
                // 避免同一会话的并发请求使刚从探针取得的 Cookie 和握手响应头失配。
                .csrf(csrf -> csrf.spa().sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy()))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler));
        // 预检先校验 Origin；授权前端仅在探针的 CSRF 处理完成后取得跨子域握手值。
        http.cors(Customizer.withDefaults()).addFilterAfter(new CrossOriginCsrfFilter(), CsrfFilter.class);
        configureAuthorization(http, environment);

        // 在 CSRF 校验前恢复真实会话，会员写接口才能区分游客（401）与已认证主体缺少 Token（403）。
        http.addFilterBefore(new RequestAuthenticationFilter(authenticator, entryPoint, trustResolver),
                CsrfFilter.class);
        return http.build();
    }

    private static void configureAuthorization(HttpSecurity http, Environment environment) {
        http.authorizeHttpRequests(requests -> {
            // ERROR 分派负责渲染原始请求的失败结果，应保留原有错误语义，避免再次触发鉴权。
            requests.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                    .requestMatchers("/api/v1/public/**", "/actuator/health", "/actuator/health/**",
                            "/actuator/info")
                    .permitAll();
            // 性能探针只接受本机直连读取；混合生产 Profile 时仍走默认拒绝规则。
            if (environment.matchesProfiles("perf & !prod")) {
                requests.requestMatchers(HttpMethod.GET, "/actuator/metrics", "/actuator/metrics/**")
                        .access(IpAddressAuthorizationManager.hasIpAddress("127.0.0.1"));
            }
            if (environment.matchesProfiles("dev & !prod")) {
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
