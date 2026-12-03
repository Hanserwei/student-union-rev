package com.studentunion.report.application.review;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.report.domain.review.ReviewDecision;

/** 仅供目标报告所属城市的授权人员查看的历史决策；奖励素材及凭证核验分别记录。 */
public record ReviewEventView(UUID eventId, UUID reviewerUserId, ReviewDecision decision, boolean complianceVerified,
        boolean evidenceVerified, boolean authorizedMediaBonus, @Nullable String reason, Instant occurredAt) {
}
