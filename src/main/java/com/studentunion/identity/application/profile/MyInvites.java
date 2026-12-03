package com.studentunion.identity.application.profile;

import com.studentunion.shared.domain.PageResult;

/** 本人邀请码、累计邀请计数及脱敏记录。 */
public record MyInvites(String inviteCode, long qualifiedCount, long pendingCount, PageResult<InviteRecord> records) {}
