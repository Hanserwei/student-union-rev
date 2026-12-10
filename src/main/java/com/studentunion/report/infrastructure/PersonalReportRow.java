package com.studentunion.report.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.PublishedListingCardSummary;
import com.studentunion.report.application.view.PersonalReport;
import com.studentunion.report.domain.review.ReviewStatus;

/**
 * 仅供本人读模型组装使用的报告状态与审核反馈。
 *
 * @param id 报告的稳定标识，用于定位同一份投稿
 * @param listingId 被评价档案的稳定标识，按报告所属城市核对归属
 * @param value 投稿人给出的性价比评分，范围为 1 至 5 星
 * @param recommendation 投稿人给出的推荐评分，范围为 1 至 5 星
 * @param summary 从体验正文截取的前 120 个字符，供作者在个人列表识别投稿
 * @param anonymous 是否隐藏公开署名，游客提交的报告始终匿名
 * @param evidence 投稿时绑定的审核凭证张数，范围为 0 至 9
 * @param status 该报告当前的人工审核进度，合规撤销后仍保留已通过的事实
 * @param feedback 仅在报告已驳回时提供给作者的审核意见，其余状态为空
 * @param created 本人提交此报告的 UTC 时刻
 * @param published 本次有效发布的 UTC 起点，尚未发布或合规已撤销时为空
 */
public record PersonalReportRow(
        UUID id,
        UUID listingId,
        int value,
        int recommendation,
        String summary,
        boolean anonymous,
        int evidence,
        ReviewStatus status,
        @Nullable String feedback,
        Instant created,
        @Nullable Instant published) {
    static PersonalReportRow read(ResultSet rs) throws SQLException {
        Timestamp published = rs.getTimestamp("published_at");
        return new PersonalReportRow(rs.getObject("id", UUID.class), rs.getObject("listing_id", UUID.class),
                rs.getInt("value_rating"), rs.getInt("recommendation_rating"), rs.getString("excerpt"),
                rs.getBoolean("anonymous"),
                rs.getInt("evidence_count"), ReviewStatus.valueOf(rs.getString("review_status")),
                rs.getString("feedback"),
                rs.getTimestamp("created_at").toInstant(), published == null ? null : published.toInstant());
    }

    /** 合并当前仍公开的卡片，档案撤下后作者仍可读取自己的报告。 */
    public PersonalReport withCard(@Nullable PublishedListingCardSummary card) {
        return new PersonalReport(id, card, value, recommendation, summary, anonymous, evidence, status, feedback,
                created, published);
    }
}
