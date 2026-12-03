package com.studentunion.shared.security;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("SecurityContext 领域主体解析")
class CurrentUserResolverTests {

    private final CurrentUserResolver resolver = new CurrentUserResolver(new AuthenticationTrustResolverImpl());

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("缺少认证上下文时返回匿名领域主体")
    void resolvesMissingAuthentication() {
        assertThat(resolver.resolve()).isEqualTo(CurrentUser.guest());
    }

    @Test
    @DisplayName("Spring Security 的匿名认证对象仍映射为匿名主体")
    void resolvesAnonymousAuthentication() {
        Authentication authentication = new AnonymousAuthenticationToken("test-key", "anonymous",
                List.of(new SimpleGrantedAuthority(ActorRole.GUEST.authority())));
        SecurityContextHolder.getContext().setAuthentication(authentication);

        assertThat(resolver.resolve()).isEqualTo(CurrentUser.guest());
    }

    @Test
    @DisplayName("未完成服务端认证的主体映射为匿名状态")
    void resolvesUnauthenticatedPrincipal() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.unauthenticated("principal-1", null));

        assertThat(resolver.resolve()).isEqualTo(CurrentUser.guest());
    }

    @Test
    @DisplayName("解析已认证主体的标识和认可角色，过滤其他权限及 GUEST")
    void resolvesVerifiedDomainRoles() {
        List<GrantedAuthority> authorities = List.of(
                new SimpleGrantedAuthority(ActorRole.MEMBER.authority()),
                new SimpleGrantedAuthority(ActorRole.REVIEWER.authority()),
                new SimpleGrantedAuthority(ActorRole.GUEST.authority()),
                new SimpleGrantedAuthority("SCOPE_read"),
                () -> null);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("principal-1", null, authorities));

        CurrentUser user = resolver.resolve();

        assertThat(user.principalId()).isEqualTo("principal-1");
        assertThat(user.roles()).containsExactlyInAnyOrder(ActorRole.MEMBER, ActorRole.REVIEWER);
        assertThat(user.isAuthenticated()).isTrue();
    }

    @Test
    @DisplayName("具有认证状态但缺少认可业务角色时拒绝领域主体解析")
    void rejectsPrincipalWithoutDomainRoles() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("principal-1", null, List.of(
                        new SimpleGrantedAuthority(ActorRole.GUEST.authority()),
                        new SimpleGrantedAuthority("SCOPE_read"))));

        assertThatThrownBy(resolver::resolve).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("空白主体标识不能进入领域或审计上下文")
    void rejectsBlankPrincipalId() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(" ", null,
                        List.of(new SimpleGrantedAuthority(ActorRole.MEMBER.authority()))));

        assertThatThrownBy(resolver::resolve).isInstanceOf(AccessDeniedException.class);
    }
}
