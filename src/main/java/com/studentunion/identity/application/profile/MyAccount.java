package com.studentunion.identity.application.profile;

import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ActorRole;

/** 当前账号个人中心投影，收藏数量只计仍可公开浏览的档案。 */
public record MyAccount(UUID userId, String username, String displayName, @Nullable String avatarUrl,
        Set<ActorRole> roles, String inviteCode, TelegramBindingView telegram, long favoriteCount) {}
