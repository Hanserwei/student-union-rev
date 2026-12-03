package com.studentunion.report.application.view;

import java.time.Instant;
import java.util.UUID;

/** 已授权审核员的待审列表项，仅展示目标、摘要和附件数量。 */
public record ReviewQueueItem(UUID reportId, UUID listingId, String excerpt, int evidenceCount, Instant createdAt) {}
