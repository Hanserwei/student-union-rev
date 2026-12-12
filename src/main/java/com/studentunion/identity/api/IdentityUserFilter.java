package com.studentunion.identity.api;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ActorRole;

/**
 * 账号检索的组合条件，所有非空条件取交集。
 *
 * @param query 站内用户名、昵称、邀请码或 Telegram 编号的检索词，空值不限制
 * @param status ACTIVE 或 SUSPENDED，忽略大小写，空值或空白不限制
 * @param role 账号须持有的站内角色，空值不限制
 */
public record IdentityUserFilter(@Nullable String query, @Nullable String status, @Nullable ActorRole role) {}
