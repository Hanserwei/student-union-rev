package com.studentunion.media.application.admin.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** 一次凭证访问的授权结果。匿名上传、未知对象及无城市上下文的拒绝均保留原有缺值。 */
public record EvidenceAccessEntry(UUID id, @Nullable UUID assetId, @Nullable UUID reportId, @Nullable UUID actorUserId,
        List<String> actorRoles, @Nullable String cityCode, EvidenceAccessAction action, boolean granted,
        String reason, String traceId, Instant occurredAt) {}
