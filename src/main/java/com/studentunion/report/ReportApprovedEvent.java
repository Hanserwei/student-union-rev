package com.studentunion.report;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.DomainEvent;

/**
 * 已核验报告首次公开的事实。游客作者为空，消费者按 eventId 幂等处理。
 *
 * @param eventId 此次报告首次通过事件的唯一标识，奖励消费者据此去重
 * @param occurredAt 服务端确认报告通过并产生此事件的 UTC 时刻
 * @param reportId 本次投稿的报告标识，用于定位报告及其审核流水
 * @param cityCode 报告及关联档案的归属城市代码
 * @param listingId 被评价档案的稳定标识，按报告所属城市核对归属
 * @param authorUserId 投稿时认证的站内账号标识，游客为空，匿名会员仍按账号结算
 * @param hasVerifiedEvidence 审核员确认报告的私有体验凭证有效。与授权实拍奖励分别判定
 * @param publishedAt 报告本次通过审核并开始公开的 UTC 时刻
 * @param authorizedMediaBonus 审核员独立确认素材符合实拍奖励条件的标记
 */
public record ReportApprovedEvent(
        UUID eventId,
        Instant occurredAt,
        UUID reportId,
        CityCode cityCode,
        UUID listingId,
        @Nullable UUID authorUserId,
        boolean hasVerifiedEvidence,
        Instant publishedAt,
        boolean authorizedMediaBonus)
        implements DomainEvent {
}
