package com.studentunion.report.application.view;

import java.time.Instant;
import java.util.UUID;

import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.domain.review.ReviewStatus;

/**
 * 各审核状态的工作台摘要，携带当前版本供下一次决策比较。
 *
 * @param reportId 本次投稿的报告标识，用于定位报告及其审核流水
 * @param listingId 被评价档案的稳定标识，按报告所属城市核对归属
 * @param excerpt 审核队列展示的体验正文摘录，最多 120 个字符
 * @param evidenceCount 提交时绑定的私有凭证数量，范围为 0 至 9 张
 * @param createdAt 服务端记录报告初次提交的 UTC 时刻
 * @param reviewStatus 该投稿的人工审核进度，包括待审、通过和驳回
 * @param complianceStatus 报告当前的合规结论，撤销后立即失去公开资格
 * @param pinned 该报告在所属档案的公开列表中是否优先展示
 * @param version 工作台读到的报告聚合版本，后续写入以此检测并发修改
 * @param displayCode 关联档案当前的公开展示编号，在所属城市内定位
 * @param stageName 关联档案对外使用的花名
 * @param anonymous 是否隐藏公开署名，游客提交的报告始终匿名
 * @param guestSubmission 投稿时是否没有站内账号，用于区分游客与匿名会员
 */
public record ReviewQueueItem(
        UUID reportId,
        UUID listingId,
        String excerpt,
        int evidenceCount,
        Instant createdAt,
        ReviewStatus reviewStatus,
        ComplianceStatus complianceStatus,
        boolean pinned,
        long version,
        String displayCode,
        String stageName,
        boolean anonymous,
        boolean guestSubmission) {}
