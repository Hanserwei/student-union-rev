package com.studentunion.shared.security;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;

final class RequestAuthenticationFilter extends OncePerRequestFilter {

    private final RequestAuthenticator authentication;
    private final AuthenticationEntryPoint entryPoint;
    private final AuthenticationTrustResolver trustResolver;

    RequestAuthenticationFilter(RequestAuthenticator authentication, AuthenticationEntryPoint entryPoint,
            AuthenticationTrustResolver trustResolver) {
        this.authentication = authentication;
        this.entryPoint = entryPoint;
        this.trustResolver = trustResolver;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            try {
                authentication.authenticate(request).ifPresent(this::setAuthentication);
            } catch (AuthenticationException exception) {
                // 无论校验失败发生在哪个环节，都释放认证状态并通过统一入口屏蔽底层凭据细节。
                SecurityContextHolder.clearContext();
                entryPoint.commence(request, response, exception);
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private void setAuthentication(Authentication principal) {
        if (!trustResolver.isAuthenticated(principal)) {
            throw new BadCredentialsException("Authentication provider did not verify the credentials");
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(principal);
        SecurityContextHolder.setContext(context);
    }
}
