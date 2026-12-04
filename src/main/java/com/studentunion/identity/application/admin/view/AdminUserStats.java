package com.studentunion.identity.application.admin.view;

/** 全站账号、已绑定 Telegram、角色授权及邀请关系的计数，多角色账号可同时贡献给两个角色指标。 */
public record AdminUserStats(long totalUsers, long activeUsers, long suspendedUsers, long telegramBoundUsers,
        long reviewerCount, long adminCount, long newUsersLast24h, long qualifiedReferrals, long pendingReferrals) {}
