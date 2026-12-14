package com.studentunion.shared.security;

import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithSecurityContextFactory;

/** 模拟主体与生产安全链共用领域权限名，避免测试角色与实际授权规则脱节。 */
final class ActorSecurityContextFactory implements WithSecurityContextFactory<WithActor> {
    @Override
    public SecurityContext createSecurityContext(WithActor actor) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(actor.username(), null,
                List.of(new SimpleGrantedAuthority(actor.value().authority()))));
        return context;
    }
}
