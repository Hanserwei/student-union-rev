package com.studentunion.report.api;

import java.time.Instant;
import java.util.UUID;

/**
 * 单份报告在授权城市的审核快照。只保留正文短摘要和可审阅凭证数量，不返回附件或作者信息。
 *
 * @param reportId 报告的稳定标识
 * @param listingId 关联档案的稳定标识
 * @param displayCode 关联档案在本城的当前展示编号
 * @param stageName 关联档案的当前花名
 * @param excerpt 最多 120 个 Unicode 码点的正文摘要，疑似含敏感信息时隐去
 * @param evidenceCount 当前可审阅的私有凭证数量，已过期或已销毁的凭证不计入
 * @param anonymous 是否隐藏公开署名，游客投稿始终为真
 * @param guestSubmission 是否由游客投稿，匿名会员此项为假
 * @param reviewStatus 审核结论编码，取 PENDING_REVIEW、APPROVED 或 REJECTED
 * @param complianceStatus 当前合规结论编码，撤销后为 REVOKED
 * @param pinned 当前是否在所属档案的公开列表置顶
 * @param createdAt 报告初次提交的 UTC 时间，读取详情时一并返回
 * @param version 本次读取的报告版本，提交决策时须原样回传
 */
public record ReportReviewSnapshot(
        UUID reportId,
        UUID listingId,
        String displayCode,
        String stageName,
        String excerpt,
        int evidenceCount,
        boolean anonymous,
        boolean guestSubmission,
        String reviewStatus,
        String complianceStatus,
        boolean pinned,
        Instant createdAt,
        long version) {}
