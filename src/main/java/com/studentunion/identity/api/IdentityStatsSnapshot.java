package com.studentunion.identity.api;

/**
 * 全站账号运营统计。持有多个角色的账号分别计入各角色人数。
 *
 * @param totalUsers 已注册账号总数，包含停用账号
 * @param activeUsers 当前启用的账号数
 * @param suspendedUsers 当前停用的账号数
 * @param telegramBoundUsers 已绑定 Telegram 的账号数
 * @param reviewerCount 持有审核员角色的账号数
 * @param adminCount 持有管理员角色的账号数
 * @param newUsersLast24h 查询时刻往前 24 小时内注册的账号数
 * @param qualifiedReferrals 已生效的邀请关系数
 * @param pendingReferrals 等待受邀人绑定 Telegram 的邀请关系数
 */
public record IdentityStatsSnapshot(
        long totalUsers,
        long activeUsers,
        long suspendedUsers,
        long telegramBoundUsers,
        long reviewerCount,
        long adminCount,
        long newUsersLast24h,
        long qualifiedReferrals,
        long pendingReferrals) {}
