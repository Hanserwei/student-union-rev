package com.studentunion.report.domain.review;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** 一次审核动作对应一条只追加的私有记录。包含审核主体、结论和说明，与对外事件独立。 */
public record ReportReviewEvent(UUID id, UUID reportId, UUID reviewerUserId, ReviewDecision decision,
        boolean complianceVerified, boolean evidenceVerified, @Nullable String reason, Instant occurredAt, boolean authorizedMediaBonus) {
}
