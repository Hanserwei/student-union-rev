package com.studentunion.incentive.application.personal.view;

import java.time.Instant;
import java.util.UUID;

/** 个人积分流水展示金额、变动后余额和用途，内部幂等键仅供服务端核账。 */
public record PointsLedgerEntry(UUID id, String entryType, long availableDelta, long frozenDelta,
        long availableBalanceAfter, long frozenBalanceAfter, String referenceType, UUID referenceId,
        String description, Instant occurredAt) {}
