package com.studentunion.report.application.view;

import java.time.Instant;
import java.util.UUID;

import com.studentunion.report.domain.review.ReviewStatus;

/**
 * 提交回执。奖励资格仅取决于服务端确认的会员身份，最终奖励须等审核通过。
 *
 * @param reportId 本次投稿的报告标识，用于定位报告及其审核流水
 * @param displayCode 关联档案当前的公开展示编号，在所属城市内定位
 * @param reviewStatus 投稿成功后的初始审核状态，为待审
 * @param rewardEligible 本次投稿是否有可结算奖励的认证账号，实际入账以审核通过为前提
 * @param evidenceCount 提交时绑定的私有凭证数量，范围为 0 至 9 张
 * @param submittedAt 服务端受理本次投稿的 UTC 时刻
 */
public record SubmissionReceipt(
        UUID reportId,
        String displayCode,
        ReviewStatus reviewStatus,
        boolean rewardEligible,
        int evidenceCount,
        Instant submittedAt) {
}
