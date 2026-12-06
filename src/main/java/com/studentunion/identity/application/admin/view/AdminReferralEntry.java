package com.studentunion.identity.application.admin.view;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

import com.studentunion.identity.domain.referral.ReferralStatus;

/**
 * 后台邀请台账保留原始归因，解绑不会清除已生效邀请。
 *
 * @param id 后台可追溯的邀请关系标识
 * @param inviterUserId 提供邀请码的站内账号 UUID
 * @param inviteeUserId 使用邀请码注册的站内账号 UUID
 * @param inviterUsername 邀请人当前用户名
 * @param inviterDisplayName 邀请人当前昵称
 * @param inviteeUsername 受邀人当前用户名
 * @param inviteeDisplayName 受邀人当前昵称
 * @param inviteCodeUsed 注册时实际提交并匹配到邀请人的邀请码
 * @param status 邀请关系已生效或仍等待被邀请人绑定 Telegram
 * @param createdAt 建立邀请关系的 UTC 时间
 * @param qualifiedAt 邀请首次满足生效条件的 UTC 时间，待生效时为空
 */
public record AdminReferralEntry(
        UUID id,
        UUID inviterUserId,
        UUID inviteeUserId,
        @Schema(accessMode = Schema.AccessMode.READ_ONLY) String inviterUsername,
        @Schema(accessMode = Schema.AccessMode.READ_ONLY) String inviterDisplayName,
        @Schema(accessMode = Schema.AccessMode.READ_ONLY) String inviteeUsername,
        @Schema(accessMode = Schema.AccessMode.READ_ONLY) String inviteeDisplayName,
        String inviteCodeUsed,
        ReferralStatus status,
        Instant createdAt,
        @Nullable Instant qualifiedAt) {}
