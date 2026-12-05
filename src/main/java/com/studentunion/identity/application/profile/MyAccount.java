package com.studentunion.identity.application.profile;

import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ActorRole;

/**
 * 当前账号个人中心投影，收藏数量只计仍可公开浏览的档案。
 *
 * @param userId 当前登录会员的站内账号 UUID
 * @param username 用于登录的注册用户名
 * @param displayName 该会员当前公开展示的昵称
 * @param avatarUrl 当前头像地址，未设置时为空
 * @param roles 当前账号已授予的站内角色
 * @param inviteCode 可用于邀请他人注册的个人邀请码
 * @param telegram 本人可见的 Telegram 绑定资料
 * @param favoriteCount 该会员当前可见的已收藏档案数
 */
public record MyAccount(
        UUID userId,
        String username,
        String displayName,
        @Nullable String avatarUrl,
        Set<ActorRole> roles,
        String inviteCode,
        TelegramBindingView telegram,
        long favoriteCount) {}
