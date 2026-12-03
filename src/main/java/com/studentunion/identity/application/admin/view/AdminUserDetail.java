package com.studentunion.identity.application.admin.view;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.identity.domain.account.AccountStatus;
import com.studentunion.shared.domain.ActorRole;

/** 会员治理详情，所有计数与角色、绑定和分城都读取自同一快照。 */
public record AdminUserDetail(UUID userId, String username, String displayName, @Nullable String avatarUrl,
        String inviteCode, AccountStatus status, Set<ActorRole> roles, Set<String> grantedReviewCities,
        AdminTelegramBinding telegram, long activeSessionCount, long qualifiedReferralCount, long favoriteCount,
        long version, Instant createdAt, Instant modifiedAt) {}
