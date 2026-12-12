package com.studentunion.report;

import java.time.Instant;
import java.util.UUID;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.DomainEvent;

/**
 * 报告及其凭证关联已写入本次投稿事务。待审通知不携带作者标识、正文或凭证引用。
 *
 * @param eventId 本次投稿事件的唯一标识，重投时供消费者去重
 * @param reportId 新建的待审报告标识
 * @param listingId 投稿所引用档案的稳定标识
 * @param cityCode 报告所属城市，供通知按审核范围分发
 * @param displayCode 关联档案在投稿时的当前展示编号
 * @param evidenceCount 本次投稿已绑定的私有凭证数量，范围为 0 至 9 张
 * @param anonymous 是否隐藏公开署名，游客投稿始终为真
 * @param guestSubmission 是否由游客投稿，用于区分游客和匿名会员
 * @param occurredAt 服务端受理投稿的 UTC 时刻，与提交回执一致
 */
public record ReportSubmittedEvent(
        UUID eventId,
        UUID reportId,
        UUID listingId,
        CityCode cityCode,
        String displayCode,
        int evidenceCount,
        boolean anonymous,
        boolean guestSubmission,
        Instant occurredAt) implements DomainEvent {}
