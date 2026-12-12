package com.studentunion.content.domain.announcement;

import java.time.Instant;

/**
 * 公告发布动作和公开生效时间独立，预约时前者更早。
 * @param effectiveAt 本批次的 UTC 生效时间
 * @param occurredAt 管理员决定发布的 UTC 时间
 */
public record AnnouncementSchedule(Instant effectiveAt, Instant occurredAt) {}
