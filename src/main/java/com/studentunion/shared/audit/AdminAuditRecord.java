package com.studentunion.shared.audit;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * 一次已提交的后台操作，记录当时主体、服务端追踪标识及允许留存的结构化属性。
 *
 * @param id 不可变审计记录的唯一标识
 * @param actorUserId 执行该操作的站内账号 UUID
 * @param actorRoles 操作发生时的角色名称快照，供追溯当时的权限
 * @param module 发出该条审计的业务模块名
 * @param action 已执行操作的稳定业务动作编码
 * @param targetType 被操作资源的类型，用于解释目标标识
 * @param targetId 在该资源类型下定位审计目标的标识
 * @param cityCode 操作实际归属的城市，全站操作可为空
 * @param reason 操作留存的审计原因，该动作未记录原因时为空
 * @param detailJson 从允许的结构化字段中记录的操作结果或变更信息
 * @param traceId 服务端链路标识，供关联请求日志与响应头
 * @param occurredAt 受审计操作发生的 UTC 时间
 */
public record AdminAuditRecord(
        UUID id,
        UUID actorUserId,
        List<String> actorRoles,
        String module,
        String action,
        String targetType,
        String targetId,
        @Nullable String cityCode,
        @Nullable String reason,
        JsonNode detailJson,
        String traceId,
        Instant occurredAt) {}
