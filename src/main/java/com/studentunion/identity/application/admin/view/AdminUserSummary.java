package com.studentunion.identity.application.admin.view;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.studentunion.identity.domain.account.AccountStatus;
import com.studentunion.shared.domain.ActorRole;

/**
 * 会员检索条目，仅列出定位、判断角色和执行版本化治理所需资料。
 *
 * @param userId 后台列表中账号的站内 UUID
 * @param username 该账号的登录用户名
 * @param displayName 该账号当前的公开昵称
 * @param inviteCode 该会员可分享的注册邀请码
 * @param status 账号当前启用或停用状态
 * @param roles 已授予账号的站内角色集合
 * @param telegramBound 账号当前是否存在 Telegram 绑定
 * @param version 列表读取时的账号聚合版本，用于后续乐观锁校验
 * @param createdAt 账号注册时间（UTC）
 */
public record AdminUserSummary(
        UUID userId,
        String username,
        String displayName,
        String inviteCode,
        AccountStatus status,
        Set<ActorRole> roles,
        boolean telegramBound,
        long version,
        Instant createdAt) {}
