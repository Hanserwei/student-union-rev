package com.studentunion.identity.application.admin.view;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.studentunion.identity.domain.account.AccountStatus;
import com.studentunion.shared.domain.ActorRole;

/** 会员检索条目，仅列出定位、判断角色和执行版本化治理所需资料。 */
public record AdminUserSummary(UUID userId, String username, String displayName, String inviteCode,
        AccountStatus status, Set<ActorRole> roles, boolean telegramBound, long version, Instant createdAt) {}
