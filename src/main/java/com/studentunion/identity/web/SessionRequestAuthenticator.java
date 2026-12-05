package com.studentunion.identity.web;

import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import com.studentunion.identity.application.session.SessionService;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.security.RequestAuthenticator;

/** 将有效会话映射为稳定 UUID 主体，供安全过滤链接入。 */
@Component
public final class SessionRequestAuthenticator implements RequestAuthenticator {
    private final SessionCookies cookies;
    private final SessionService sessions;
    SessionRequestAuthenticator(SessionCookies cookies, SessionService sessions) {
        this.cookies = cookies;
        this.sessions = sessions;
    }

    /** 失效 Cookie 继续匿名处理。抛出认证异常会让过滤器短路公开登录页，阻断重新登录。 */
    @Override
    public Optional<Authentication> authenticate(HttpServletRequest request) {
        return cookies.read(request).flatMap(sessions::resolve).map(user ->
                UsernamePasswordAuthenticationToken.authenticated(user.principalId(), null, user.roles().stream()
                        .map(ActorRole::authority).map(SimpleGrantedAuthority::new).toList()));
    }
}
