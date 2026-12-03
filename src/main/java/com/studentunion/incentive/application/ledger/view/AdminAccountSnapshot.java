package com.studentunion.incentive.application.ledger.view;

import java.util.UUID;

/** 管理端核账余额及账户版本；未开户时版本与所有余额均为零。 */
public record AdminAccountSnapshot(UUID userId, long availablePoints, long frozenPoints, long reputationScore,
        int approvedReportCount, long version) {}
