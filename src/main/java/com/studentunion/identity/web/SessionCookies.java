package com.studentunion.identity.web;

import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseCookie;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.stereotype.Component;

import com.studentunion.identity.application.session.IdentitySessionProperties;

/** 集中处理浏览器会话的读写属性，保证退出时清理与签发时使用同一路径。 */
@Component
public final class SessionCookies {
    private final IdentitySessionProperties properties;

    /** Cookie 与服务端会话直接复用同一有效期。 */
    public SessionCookies(IdentitySessionProperties properties) {
        this.properties = properties;
    }

    /** 只读取配置的会话 Cookie。 */
    public Optional<String> read(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        return Arrays.stream(cookies).filter(cookie -> properties.cookieName().equals(cookie.getName()))
                .map(Cookie::getValue).findFirst();
    }

    /** 为成功认证的令牌生成浏览器响应头。 */
    public String issue(String raw) {
        return cookie(raw, properties.lifetime());
    }

    /** 用相同作用域下的零秒有效期覆盖原 Cookie。 */
    public String expire() {
        return cookie("", Duration.ZERO);
    }

    /** 认证边界变化后清理旧 CSRF 凭据，下次安全 GET 将由现有 SPA 过滤器签发新值。 */
    public void clearCsrf(HttpServletRequest request, HttpServletResponse response) {
        CookieCsrfTokenRepository.withHttpOnlyFalse().saveToken(null, request, response);
    }

    private String cookie(String value, Duration age) {
        return ResponseCookie.from(properties.cookieName(), value).httpOnly(true).secure(properties.secure())
                .sameSite("Lax").path("/").maxAge(age).build().toString();
    }
}
