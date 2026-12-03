package com.studentunion.shared.domain;

import java.util.Arrays;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

/**
 * 服务端认可的主体角色及其 Spring Security 权限字符串。
 * GUEST 用于表示匿名主体，已认证主体的角色集合由服务端身份校验结果确定。
 */
public enum ActorRole {
    /** 匿名主体的领域角色。 */
    GUEST,
    /** 有效登录的普通会员。 */
    MEMBER,
    /** 具有审核资格的主体，操作具体资源仍需对象级授权。 */
    REVIEWER,
    /** 具有管理资格的主体，仍受服务端资源与合规约束。 */
    ADMIN;

    /**
     * 返回 Spring Security 的 hasRole 等接口使用的无前缀角色名。
     *
     * @return 与枚举值一致的角色名
     */
    public String roleName() {
        return name();
    }

    /**
     * 返回与角色名对应的 GrantedAuthority 字符串。
     *
     * @return 带 ROLE_ 前缀的权限名
     */
    public String authority() {
        return "ROLE_" + roleName();
    }

    /**
     * 从权限字符串识别领域角色，未知权限和无法用字符串表示的权限均返回空。
     * 认证适配层还需依据主体的认证状态排除 GUEST。
     *
     * @param authority GrantedAuthority 的字符串表示，允许为空
     * @return 完全匹配的角色，区分大小写
     */
    public static Optional<ActorRole> fromAuthority(@Nullable String authority) {
        return Arrays.stream(values())
                .filter(role -> role.authority().equals(authority))
                .findFirst();
    }
}
