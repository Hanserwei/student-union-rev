package com.studentunion.report.web.review;

import java.time.Instant;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/** 三项合规结论须独立确认。奖励素材授权与私有凭证真实性分别判定。 */
record ApprovalRequest(boolean adultVerified, boolean contentLawful, boolean publicationAuthorized,
        boolean evidenceVerified, boolean authorizedMediaBonus, @Nullable Instant verifiedAt,
        boolean publicSignatureAuthorized, @Nullable String publicVerifierLabel, @NotNull @PositiveOrZero Long expectedVersion) {}
