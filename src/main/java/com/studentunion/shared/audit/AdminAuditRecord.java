package com.studentunion.shared.audit;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/** 一次已提交的后台操作，记录当时主体、服务端追踪标识及允许留存的结构化属性。 */
public record AdminAuditRecord(UUID id, UUID actorUserId, List<String> actorRoles, String module,
        String action, String targetType, String targetId, @Nullable String cityCode, @Nullable String reason,
        JsonNode detailJson, String traceId, Instant occurredAt) {}
