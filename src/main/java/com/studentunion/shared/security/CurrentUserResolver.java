package com.studentunion.shared.security;

import java.util.EnumSet;

import org.jspecify.annotations.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;

/**
 * 将当前 SecurityContext 中经服务端验证的认证主体转换为领域用户。
 * 领域角色来自 ActorRole 的统一权限映射，匿名或未认证状态映射为 GUEST。
 */
@Component
public final class CurrentUserResolver {

    private final AuthenticationTrustResolver trustResolver;

    /**
     * 使用安全过滤链共用的信任判定规则。
     *
     * @param trustResolver 认证状态与匿名主体判定器
     */
    public CurrentUserResolver(AuthenticationTrustResolver trustResolver) {
        this.trustResolver = trustResolver;
    }

    /**
     * 解析当前线程的领域主体，忽略非领域权限以及已认证主体中的 GUEST 权限。
     * 已认证主体缺少有效标识或可识别的业务角色时拒绝访问，避免产生错误的审计身份。
     *
     * @return 符合领域不变式的当前用户
     * @throws AccessDeniedException 已认证主体无法映射为有效的领域用户
     */
    public CurrentUser resolve() {
        @Nullable Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !trustResolver.isAuthenticated(authentication)) {
            return CurrentUser.guest();
        }

        EnumSet<ActorRole> roles = EnumSet.noneOf(ActorRole.class);
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            ActorRole.fromAuthority(authority.getAuthority())
                    .filter(role -> role != ActorRole.GUEST)
                    .ifPresent(roles::add);
        }

        @Nullable String principalId = authentication.getName();
        if (principalId == null || principalId.isBlank() || roles.isEmpty()) {
            throw new AccessDeniedException("Authenticated principal has no valid domain identity or role");
        }
        return new CurrentUser(principalId, roles);
    }
}
