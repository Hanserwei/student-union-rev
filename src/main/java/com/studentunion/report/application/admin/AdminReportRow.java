package com.studentunion.report.application.admin;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.domain.review.ReviewStatus;

/**
 * 运营工作台的一条报告，档案使用当前编号，凭证仅显示提交数量。
 *
 * @param reportId 本次投稿的报告标识，用于定位报告及其审核流水
 * @param cityCode 报告及关联档案的归属城市代码
 * @param listingId 被评价档案的稳定标识，按报告所属城市核对归属
 * @param displayCode 关联档案当前的公开展示编号，在所属城市内定位
 * @param stageName 关联档案对外使用的花名
 * @param reviewStatus 该投稿的人工审核进度，包括待审、通过和驳回
 * @param complianceStatus 报告当前的合规结论，撤销后立即失去公开资格
 * @param pinned 该报告在所属档案的公开列表中是否优先展示
 * @param evidenceCount 提交时绑定的私有凭证数量，范围为 0 至 9 张
 * @param createdAt 服务端记录报告初次提交的 UTC 时刻
 * @param publishedAt 本次有效发布的 UTC 起点，待审、驳回或撤销合规后为空
 * @param version 工作台读到的报告聚合版本，后续写入以此检测并发修改
 */
public record AdminReportRow(
        UUID reportId,
        String cityCode,
        UUID listingId,
        String displayCode,
        String stageName,
        ReviewStatus reviewStatus,
        ComplianceStatus complianceStatus,
        boolean pinned,
        int evidenceCount,
        Instant createdAt,
        @Nullable Instant publishedAt,
        long version) {}
