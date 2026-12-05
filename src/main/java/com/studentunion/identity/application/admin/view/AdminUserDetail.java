package com.studentunion.identity.application.admin.view;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.identity.domain.account.AccountStatus;
import com.studentunion.shared.domain.ActorRole;

/**
 * 会员治理详情，所有计数与角色、绑定和分城都读取自同一快照。
 *
 * @param userId 被治理的站内账号 UUID
 * @param username 用于密码登录的注册用户名
 * @param displayName 会员可修改的公开昵称
 * @param avatarUrl 会员当前展示的头像地址，未设置时为空
 * @param inviteCode 该账号用于邀请其他会员注册的代码
 * @param status 账号当前启用或停用状态，决定会话是否有效
 * @param roles 站内已授予的角色集合，供后台核对权限
 * @param grantedReviewCities 该账号在授权表中的分城代码集合，空集合表示没有分配
 * @param telegram 后台可查的 Telegram 绑定摘要
 * @param activeSessionCount 当前仍有效的会话数，已吊销、过期或停用账号的会话不计入
 * @param qualifiedReferralCount 该会员作为邀请人已生效的邀请关系数
 * @param favoriteCount 该账号在收藏表中的记录数，包含当前不公开的目标
 * @param version 账号聚合的乐观锁版本，治理写入时回传
 * @param createdAt 站内账号创建时间（UTC）
 * @param modifiedAt 账号聚合最近一次修改时间（UTC）
 */
public record AdminUserDetail(
        UUID userId,
        String username,
        String displayName,
        @Nullable String avatarUrl,
        String inviteCode,
        AccountStatus status,
        Set<ActorRole> roles,
        Set<String> grantedReviewCities,
        AdminTelegramBinding telegram,
        long activeSessionCount,
        long qualifiedReferralCount,
        long favoriteCount,
        long version,
        Instant createdAt,
        Instant modifiedAt) {}
