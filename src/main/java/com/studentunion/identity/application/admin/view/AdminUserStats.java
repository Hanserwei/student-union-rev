package com.studentunion.identity.application.admin.view;

/**
 * 全站账号、已绑定 Telegram、角色授权及邀请关系的计数，多角色账号可同时贡献给两个角色指标。
 *
 * @param totalUsers 全站所有账号数，包含已停用账号
 * @param activeUsers 当前状态为 ACTIVE 的账号数
 * @param suspendedUsers 当前状态为 SUSPENDED 的账号数
 * @param telegramBoundUsers 当前存在 Telegram 绑定记录的账号数
 * @param reviewerCount 持有 REVIEWER 角色的账号数，按角色行统计
 * @param adminCount 持有 ADMIN 角色的账号数，按角色行统计
 * @param newUsersLast24h 截至查询时刻最近 24 小时内注册的账号数，按 UTC 时间计算
 * @param qualifiedReferrals 全站已满足生效条件的邀请关系数
 * @param pendingReferrals 全站仍等待被邀请人绑定 Telegram 的邀请关系数
 */
public record AdminUserStats(
        long totalUsers,
        long activeUsers,
        long suspendedUsers,
        long telegramBoundUsers,
        long reviewerCount,
        long adminCount,
        long newUsersLast24h,
        long qualifiedReferrals,
        long pendingReferrals) {}
