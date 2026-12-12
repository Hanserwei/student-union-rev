package com.studentunion.content.api;

import java.util.UUID;

/**
 * 公开播报的精确版本。置顶和排序不改变发布批次。
 * @param announcementId 公告稳定标识
 * @param publicationId 本次发布事件标识
 */
public record AnnouncementPublication(UUID announcementId, UUID publicationId) {}
