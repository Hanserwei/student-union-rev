package com.studentunion.report.application.view;

import java.time.Instant;
import java.util.UUID;

import com.studentunion.report.domain.review.ReviewStatus;

/** 提交回执。奖励资格仅取决于服务端确认的会员身份，最终奖励须等审核通过。 */
public record SubmissionReceipt(UUID reportId, String displayCode, ReviewStatus reviewStatus, boolean rewardEligible,
        int evidenceCount, Instant submittedAt) {
}
