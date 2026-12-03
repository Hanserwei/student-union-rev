package com.studentunion.incentive.application.ledger.view;

import java.time.Instant;
import java.util.UUID;

/** 不可变信誉流水。差额为有符号值，余额为该笔分录入账后的结果。 */
public record ReputationEntry(UUID id, String eventType, long delta, long balanceAfter, String referenceType,
        UUID referenceId, String description, Instant occurredAt) {}
