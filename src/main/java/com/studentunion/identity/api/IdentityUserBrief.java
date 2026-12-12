package com.studentunion.identity.api;

import java.util.Set;
import java.util.UUID;

import com.studentunion.shared.domain.ActorRole;

/**
 * 账号检索条目。邀请码和外部身份可用于匹配，结果仅保留站内定位信息和治理状态。
 *
 * @param userId 目标账号的站内 UUID
 * @param username 站内注册用户名
 * @param displayName 当前站内昵称
 * @param status 账号状态码 ACTIVE 或 SUSPENDED
 * @param roles 已授予的站内角色集合
 * @param telegramBound 是否已绑定 Telegram
 * @param version 查询时的账号版本，供治理操作回传
 */
public record IdentityUserBrief(
        UUID userId,
        String username,
        String displayName,
        String status,
        Set<ActorRole> roles,
        boolean telegramBound,
        long version) {

    /** 固化查询时的角色，避免调用方修改检索结果。 */
    public IdentityUserBrief {
        roles = Set.copyOf(roles);
    }
}
