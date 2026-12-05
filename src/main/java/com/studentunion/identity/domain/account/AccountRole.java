package com.studentunion.identity.domain.account;

import java.util.Objects;

import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.shared.domain.ActorRole;

/**
 * 账号聚合拥有的角色行，游客角色没有站内授权记录。
 *
 * @param role 授予账号的单项站内角色，可取 MEMBER、REVIEWER 或 ADMIN
 */
@Table("user_role")
record AccountRole(ActorRole role) {
    AccountRole {
        Objects.requireNonNull(role, "账号角色不能为空");
        if (role == ActorRole.GUEST) {
            throw new IllegalArgumentException("账号不能授予游客角色");
        }
    }
}
