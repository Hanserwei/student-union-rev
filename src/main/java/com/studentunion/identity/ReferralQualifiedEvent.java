package com.studentunion.identity;

import java.time.Instant;
import java.util.UUID;

import com.studentunion.shared.domain.DomainEvent;

/**
 * 被邀请会员已完成 Telegram 绑定。消费者按 eventId 幂等兑现奖励。
 *
 * @param eventId 本次资格生效事件的唯一标识，供消费者去重
 * @param occurredAt 服务端确认邀请资格生效的 UTC 时间
 * @param referralId 已生效的邀请关系标识，同一关系只发一次邀请奖励
 * @param inviterUserId 接收邀请奖励的站内账号 UUID
 * @param inviteeUserId 完成资格条件的被邀请人站内账号 UUID
 */
public record ReferralQualifiedEvent(
        UUID eventId,
        Instant occurredAt,
        UUID referralId,
        UUID inviterUserId,
        UUID inviteeUserId) implements DomainEvent {}
