package com.studentunion.shared.security.cors;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.csrf.DeferredCsrfToken;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/** 子域前端不能读取 API 域的 Cookie。只在已通过 CORS 的探针握手中提供 SPA 可回传的原始 CSRF 值。 */
public final class CrossOriginCsrfFilter extends OncePerRequestFilter {
    private static final PathPatternRequestMatcher PING =
            PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/api/v1/public/ping");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (PING.matches(request) && response.containsHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)
                && request.getAttribute(DeferredCsrfToken.class.getName()) instanceof DeferredCsrfToken token) {
            response.setHeader(ApiCorsProperties.CSRF_HEADER, token.get().getToken());
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        }
        chain.doFilter(request, response);
    }
}
