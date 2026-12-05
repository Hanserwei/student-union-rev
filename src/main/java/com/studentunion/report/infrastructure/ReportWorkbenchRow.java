package com.studentunion.report.infrastructure;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.ListingIdentitySummary;
import com.studentunion.report.application.admin.AdminReportRow;
import com.studentunion.report.application.view.ReviewQueueItem;
import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.domain.review.ReviewStatus;

/**
 * 审核队列与运营分页共用报告行，SQL 已将作者身份收窄为投稿类型。
 *
 * @param reportId 本次投稿的报告标识，用于定位报告及其审核流水
 * @param listingId 被评价档案的稳定标识，按报告所属城市核对归属
 * @param excerpt 审核队列展示的体验正文摘录，最多 120 个字符
 * @param evidenceCount 提交时绑定的私有凭证数量，范围为 0 至 9 张
 * @param createdAt 服务端记录报告初次提交的 UTC 时刻
 * @param publishedAt 本次有效发布的 UTC 起点，待审、驳回或撤销合规后为空
 * @param reviewStatus 该投稿的人工审核进度，包括待审、通过和驳回
 * @param complianceStatus 报告当前的合规结论，撤销后立即失去公开资格
 * @param pinned 该报告在所属档案的公开列表中是否优先展示
 * @param version 工作台读到的报告聚合版本，后续写入以此检测并发修改
 * @param anonymous 是否隐藏公开署名，游客提交的报告始终匿名
 * @param guestSubmission 投稿时是否没有站内账号，用于区分游客与匿名会员
 */
record ReportWorkbenchRow(
        UUID reportId,
        UUID listingId,
        String excerpt,
        int evidenceCount,
        Instant createdAt,
        @Nullable Instant publishedAt,
        ReviewStatus reviewStatus,
        ComplianceStatus complianceStatus,
        boolean pinned,
        long version,
        boolean anonymous,
        boolean guestSubmission) {

    ReviewQueueItem forReview(ListingIdentitySummary listing) {
        return new ReviewQueueItem(reportId, listingId, excerpt, evidenceCount, createdAt, reviewStatus,
                complianceStatus, pinned, version, listing.displayCode(), listing.stageName(), anonymous, guestSubmission);
    }

    AdminReportRow forAdmin(ListingIdentitySummary listing) {
        return new AdminReportRow(reportId, listing.cityCode().value(), listingId, listing.displayCode(), listing.stageName(),
                reviewStatus, complianceStatus, pinned, evidenceCount, createdAt, publishedAt, version);
    }
}
