package com.studentunion.identity.application.admin.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.identity.domain.referral.ReferralStatus;

/** 后台邀请台账保留原始归因，解绑不会清除已生效邀请。 */
public record AdminReferralEntry(UUID id, UUID inviterUserId, UUID inviteeUserId, String inviteCodeUsed,
        ReferralStatus status, Instant createdAt, @Nullable Instant qualifiedAt) {}
