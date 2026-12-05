package com.studentunion.identity.web;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.Authentication;

import com.studentunion.identity.application.session.IdentitySessionProperties;
import com.studentunion.identity.application.session.SessionService;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("浏览器会话的匿名降级与稳定主体")
class SessionRequestAuthenticatorTests {
    private final SessionService sessions = mock(SessionService.class);
    private final SessionRequestAuthenticator authenticator = new SessionRequestAuthenticator(
            new SessionCookies(new IdentitySessionProperties("SU_SESSION", Duration.ofDays(7), true)), sessions);

    @Test
    @DisplayName("未带会话的请求无需查询数据库")
    void absent() {
        assertThat(authenticator.authenticate(new MockHttpServletRequest())).isEmpty();
        verifyNoInteractions(sessions);
    }

    @Test
    @DisplayName("失效会话按匿名继续，避免公开登录或注册被提前短路")
    void stale() {
        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie("SU_SESSION", "stale"));
        when(sessions.resolve("stale")).thenReturn(Optional.empty());
        assertThat(authenticator.authenticate(request)).isEmpty();
    }

    @Test
    @DisplayName("认证主体使用稳定账号标识与领域角色，排除原始凭据")
    void valid() {
        String id = UUID.randomUUID().toString();
        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie("SU_SESSION", "valid"));
        when(sessions.resolve("valid")).thenReturn(Optional.of(new CurrentUser(id, Set.of(ActorRole.MEMBER))));

        Authentication auth = authenticator.authenticate(request).orElseThrow();
        assertThat(auth.getPrincipal()).isEqualTo(id);
        assertThat(auth.getCredentials()).isNull();
        assertThat(auth.getAuthorities()).extracting("authority").containsExactly(ActorRole.MEMBER.authority());
    }
}
