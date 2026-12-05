package com.studentunion.report.domain.review;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 一次审核动作对应一条只追加的私有记录。包含审核主体、结论和说明，与对外事件独立。
 *
 * @param id 本次审核决策的唯一标识，将私有流水与操作审计关联
 * @param reportId 本次投稿的报告标识，用于定位报告及其审核流水
 * @param reviewerUserId 作出决定的审核人站内账号标识，仅供获授权的审核与审计读取
 * @param decision 本次执行的人工决定，取通过、驳回或撤销合规
 * @param complianceVerified 本次通过决定中对成年资格、内容合法与发布授权全部核验的结论
 * @param evidenceVerified 本次决定是否确认私有凭证有效，与实拍奖励的授权判定独立
 * @param reason 驳回或撤销合规时记录的私有说明，通过时为空
 * @param occurredAt 审核决定发生的 UTC 时刻
 * @param authorizedMediaBonus 审核员独立确认素材符合实拍奖励条件的标记
 */
public record ReportReviewEvent(
        UUID id,
        UUID reportId,
        UUID reviewerUserId,
        ReviewDecision decision,
        boolean complianceVerified,
        boolean evidenceVerified,
        @Nullable String reason,
        Instant occurredAt,
        boolean authorizedMediaBonus) {
}
