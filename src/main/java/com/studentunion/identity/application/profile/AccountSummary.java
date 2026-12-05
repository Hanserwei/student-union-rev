package com.studentunion.identity.application.profile;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 仅向账号本人返回的基础资料。
 *
 * @param userId 当前已认证会员的站内账号 UUID
 * @param username 密码登录使用的注册用户名
 * @param displayName 会员当前的公开昵称
 * @param avatarUrl 该会员当前的头像地址，尚未选择头像时为空
 */
public record AccountSummary(
        UUID userId,
        String username,
        String displayName,
        @Nullable String avatarUrl) {}
