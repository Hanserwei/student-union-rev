package com.studentunion.identity.application.profile;

import com.studentunion.shared.domain.PageResult;

/**
 * 本人邀请码、累计邀请计数及脱敏记录。
 *
 * @param inviteCode 当前会员可分享的个人邀请码
 * @param qualifiedCount 已生效的邀请关系总数
 * @param pendingCount 等待被邀请人完成 Telegram 绑定的关系总数
 * @param records 本人发出的邀请，按建立时间倒序分页并隐去被邀请人的完整昵称
 */
public record MyInvites(
        String inviteCode,
        long qualifiedCount,
        long pendingCount,
        PageResult<InviteRecord> records) {}
