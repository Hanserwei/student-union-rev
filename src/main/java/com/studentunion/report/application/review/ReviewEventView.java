package com.studentunion.report.application.review;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.report.domain.review.ReviewDecision;

/**
 * 仅供目标报告所属城市的授权人员查看的历史决策；奖励素材及凭证核验分别记录。
 *
 * @param eventId 本次审核决策流水的唯一标识，可关联操作审计
 * @param reviewerUserId 作出决定的审核人站内账号标识，仅供获授权的审核与审计读取
 * @param decision 本次执行的人工决定，取通过、驳回或撤销合规
 * @param complianceVerified 本次通过决定中对成年资格、内容合法与发布授权全部核验的结论
 * @param evidenceVerified 本次决定是否确认私有凭证有效，与实拍奖励的授权判定独立
 * @param authorizedMediaBonus 审核员独立确认素材符合实拍奖励条件的标记
 * @param reason 驳回或撤销合规时记录的私有说明，通过时为空
 * @param occurredAt 审核决定发生的 UTC 时刻
 */
public record ReviewEventView(
        UUID eventId,
        UUID reviewerUserId,
        ReviewDecision decision,
        boolean complianceVerified,
        boolean evidenceVerified,
        boolean authorizedMediaBonus,
        @Nullable String reason,
        Instant occurredAt) {
}
