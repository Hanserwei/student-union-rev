package com.studentunion.identity;

import java.time.Instant;
import java.util.UUID;

import com.studentunion.shared.domain.DomainEvent;

/** 被邀请会员已完成 Telegram 绑定。消费者按 eventId 幂等兑现奖励。 */
public record ReferralQualifiedEvent(UUID eventId, Instant occurredAt, UUID referralId,
        UUID inviterUserId, UUID inviteeUserId) implements DomainEvent {}
