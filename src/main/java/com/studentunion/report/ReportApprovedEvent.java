package com.studentunion.report;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.DomainEvent;

/** 已核验报告首次公开的事实。游客作者为空，消费者按 eventId 幂等处理。 */
public record ReportApprovedEvent(UUID eventId, Instant occurredAt, UUID reportId, CityCode cityCode,
        UUID listingId, @Nullable UUID authorUserId, boolean hasVerifiedEvidence, Instant publishedAt, boolean authorizedMediaBonus)
        implements DomainEvent {
}
