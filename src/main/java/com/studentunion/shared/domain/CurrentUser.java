package com.studentunion.shared.domain;

import java.util.Arrays;
import java.util.Objects;
import java.util.Set;

import org.jspecify.annotations.Nullable;

/**
 * 当前请求的领域主体，角色集合为不可变快照。
 * 匿名主体仅持有 GUEST，已认证主体必须具有有效标识并至少持有一个非匿名角色。
 *
 * @param principalId 经服务端验证的主体标识，匿名访问时为空
 * @param roles 本次请求的不可变角色集合，匿名仅含 GUEST，已认证主体至少一项站内角色
 */
public record CurrentUser(@Nullable String principalId, Set<ActorRole> roles) {

    /**
     * 固化角色集合并维护认证状态与角色的一致性。
     *
     * @throws NullPointerException 角色集合或其元素为空
     * @throws IllegalArgumentException 已认证主体标识为空白，或主体标识与角色组合不一致
     */
    public CurrentUser {
        roles = Set.copyOf(Objects.requireNonNull(roles, "Roles must not be null"));
        if (principalId == null) {
            if (!roles.equals(Set.of(ActorRole.GUEST))) {
                throw new IllegalArgumentException("A guest must have only the GUEST role");
            }
        } else {
            if (principalId.isBlank()) {
                throw new IllegalArgumentException("An authenticated user must have a non-blank principal ID");
            }
            if (roles.isEmpty() || roles.contains(ActorRole.GUEST)) {
                throw new IllegalArgumentException("An authenticated user must have at least one non-guest role");
            }
        }
    }

    /**
     * 返回满足匿名主体不变式的领域对象。
     *
     * @return 无主体标识且仅持有 GUEST 的用户
     */
    public static CurrentUser guest() {
        return new CurrentUser(null, Set.of(ActorRole.GUEST));
    }

    /**
     * 判断主体是否具有服务端验证后的标识。
     *
     * @return 已认证主体为 true
     */
    public boolean isAuthenticated() {
        return principalId != null;
    }

    /**
     * 判断当前主体是否处于匿名状态。
     *
     * @return 匿名主体为 true
     */
    public boolean isGuest() {
        return !isAuthenticated();
    }

    /**
     * 检查主体是否实际持有指定角色，角色层级由具体授权规则决定。
     *
     * @param role 需要检查的角色
     * @return 角色存在于当前主体的角色集合时为 true
     * @throws NullPointerException 待检查角色为空
     */
    public boolean hasRole(ActorRole role) {
        return roles.contains(Objects.requireNonNull(role, "Role must not be null"));
    }

    /**
     * 检查主体是否持有任一候选角色。
     *
     * @param candidates 待检查的非空角色数组，可包含零个角色
     * @return 至少匹配一个角色时为 true
     * @throws NullPointerException 数组或检查到的角色为空
     */
    public boolean hasAnyRole(ActorRole... candidates) {
        Objects.requireNonNull(candidates, "Candidate roles must not be null");
        return Arrays.stream(candidates).anyMatch(this::hasRole);
    }
}
