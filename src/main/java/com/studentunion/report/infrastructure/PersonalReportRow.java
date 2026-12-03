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

/** 仅供本人读模型组装使用的报告状态与审核反馈。 */
public record PersonalReportRow(UUID id, UUID listingId, int value, int recommendation, String summary, boolean anonymous,
        int evidence, ReviewStatus status, @Nullable String feedback, Instant created, @Nullable Instant published) {
    static PersonalReportRow read(ResultSet rs) throws SQLException {
        @Nullable Timestamp published = rs.getTimestamp("published_at");
        return new PersonalReportRow(rs.getObject("id", UUID.class), rs.getObject("listing_id", UUID.class),
                rs.getInt("value_rating"), rs.getInt("recommendation_rating"), rs.getString("excerpt"), rs.getBoolean("anonymous"),
                rs.getInt("evidence_count"), ReviewStatus.valueOf(rs.getString("review_status")), rs.getString("feedback"),
                rs.getTimestamp("created_at").toInstant(), published == null ? null : published.toInstant());
    }

    /** 合并当前仍公开的卡片，档案撤下后作者仍可读取自己的报告。 */
    public PersonalReport withCard(@Nullable PublishedListingCardSummary card) {
        return new PersonalReport(id, card, value, recommendation, summary, anonymous, evidence, status, feedback,
                created, published);
    }
}
