package com.studentunion.identity.api;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ActorRole;

/**
 * 同一查询快照中的账号治理详情。动态分城用于核对分配记录，实际审核权限仍须在操作时校验。
 *
 * @param userId 目标账号的站内 UUID
 * @param username 站内注册用户名
 * @param displayName 当前站内昵称
 * @param status 账号状态码 ACTIVE 或 SUSPENDED
 * @param roles 已授予的站内角色集合
 * @param grantedReviewCities 动态分配的审核城市代码，未分配时为空集合
 * @param telegramBound 是否已绑定 Telegram
 * @param telegramVerifiedAt Telegram 身份最近一次核验时间（UTC），未绑定时为空
 * @param activeSessionCount 当前有效的会话数，停用账号为零
 * @param qualifiedReferralCount 作为邀请人已生效的邀请关系数
 * @param favoriteCount 收藏记录总数，包含当前未公开的档案
 * @param version 查询时的账号版本，供治理操作回传
 */
public record IdentityUserSnapshot(
        UUID userId,
        String username,
        String displayName,
        String status,
        Set<ActorRole> roles,
        Set<String> grantedReviewCities,
        boolean telegramBound,
        @Nullable Instant telegramVerifiedAt,
        long activeSessionCount,
        long qualifiedReferralCount,
        long favoriteCount,
        long version) {

    /** 固化角色与分城，确保两者始终反映读取账号时的授权记录。 */
    public IdentityUserSnapshot {
        roles = Set.copyOf(roles);
        grantedReviewCities = Set.copyOf(grantedReviewCities);
    }
}
