package com.studentunion.report.application.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.PublishedListingCardSummary;
import com.studentunion.report.domain.review.ReviewStatus;

/**
 * 仅返回给报告作者的状态。已撤下档案的卡片为空，作者仍保有自己的提交记录。
 *
 * @param reportId 本次投稿的报告标识，用于定位报告及其审核流水
 * @param listing 当前仍公开可见的关联档案卡片，档案下架或所在城市不可见时为空
 * @param valueRating 投稿人对体验性价比给出的整数星级，范围为 1 至 5
 * @param recommendationRating 投稿人给出的推荐程度，范围为 1 至 5 星
 * @param experienceSummary 体验正文的前 120 个字符，用于报告列表摘要
 * @param anonymous 是否隐藏公开署名，游客提交的报告始终匿名
 * @param evidenceCount 提交时绑定的私有凭证数量，范围为 0 至 9 张
 * @param reviewStatus 该投稿的人工审核进度，包括待审、通过和驳回
 * @param rejectionReason 驳回时记录的反馈内容，未被驳回时为空
 * @param createdAt 服务端记录报告初次提交的 UTC 时刻
 * @param publishedAt 本次有效发布的 UTC 起点，待审、驳回或撤销合规后为空
 */
public record PersonalReport(
        UUID reportId,
        @Nullable PublishedListingCardSummary listing,
        int valueRating,
        int recommendationRating,
        String experienceSummary,
        boolean anonymous,
        int evidenceCount,
        ReviewStatus reviewStatus,
        @Nullable String rejectionReason,
        Instant createdAt,
        @Nullable Instant publishedAt) {
}
