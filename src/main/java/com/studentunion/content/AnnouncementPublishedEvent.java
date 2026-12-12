package com.studentunion.content;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.DomainEvent;

/**
 * 公告发布操作已完成，预约稿件仍需等到生效时刻才能公开。消费者按事件标识去重，同一公告可再次发布。
 *
 * @param eventId 本次发布的唯一标识，重投时保持不变
 * @param announcementId 已发布公告的稳定标识
 * @param cityCode 公告实际归属的城市，空值表示全站
 * @param title 本次发布时的公告标题
 * @param publishedAt 公告开始公开的 UTC 时刻，可晚于事件发生时刻
 * @param occurredAt 服务端执行本次发布操作的 UTC 时刻
 */
public record AnnouncementPublishedEvent(
        UUID eventId,
        UUID announcementId,
        @Nullable CityCode cityCode,
        String title,
        Instant publishedAt,
        Instant occurredAt) implements DomainEvent {}
