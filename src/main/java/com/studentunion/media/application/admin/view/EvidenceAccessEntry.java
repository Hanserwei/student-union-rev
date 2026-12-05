package com.studentunion.media.application.admin.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 一次凭证访问的授权结果。匿名上传、未知对象及无城市上下文的拒绝均保留原有缺值。
 *
 * @param id 这次凭证访问决定的审计记录标识
 * @param assetId 被访问的私有凭证标识，操作未关联具体资产时为空
 * @param reportId 操作对应的报告标识，未关联报告时为空
 * @param actorUserId 发起访问的站内账号标识，匿名或无账号主体时为空
 * @param actorRoles 该次访问发生时记录的主体角色快照
 * @param cityCode 审计发生时记录的城市代码，没有城市上下文时为空
 * @param action 被审计的凭证操作，例如认领、读取元数据或预览
 * @param granted 该次操作是否获得服务端授权
 * @param reason 可向管理端展示的授权结论或拒绝原因，采用审计白名单
 * @param traceId 用于关联请求与服务端日志的链路标识
 * @param occurredAt 该次访问决定记录的 UTC 时间
 */
public record EvidenceAccessEntry(
        UUID id,
        @Nullable UUID assetId,
        @Nullable UUID reportId,
        @Nullable UUID actorUserId,
        List<String> actorRoles,
        @Nullable String cityCode,
        EvidenceAccessAction action,
        boolean granted,
        String reason,
        String traceId,
        Instant occurredAt) {}
