package com.studentunion.report.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.report.application.view.PublicReportDetail;
import com.studentunion.report.application.view.ReportAuthor;
import com.studentunion.report.application.view.PublicVerification;
import com.studentunion.report.application.view.ReportListing;

/** 公开详情的 SQL 候选行，关联档案仍待应用层核验。 */
public record PublicDetailRow(PublicSummaryRow report, UUID listingId, @Nullable String height, String age,
        @Nullable String bodyType, @Nullable String similarity, List<String> services, @Nullable String weight, PublicVerification verification) {
    static PublicDetailRow read(ResultSet rs) throws SQLException {
        Timestamp verifiedAt = rs.getTimestamp("verified_at");
        return new PublicDetailRow(PublicSummaryRow.read(rs), rs.getObject("listing_id", UUID.class), rs.getString("height_label"),
                rs.getString("age_bracket"), rs.getString("body_type_label"), rs.getString("photo_similarity_label"),
                List.of((String[]) rs.getArray("service_items").getArray()), rs.getString("weight_label"),
                new PublicVerification(verifiedAt == null ? null : verifiedAt.toInstant(), rs.getString("public_verifier_label")));
    }

    /** 以已经核实可见的档案和白名单作者构造详情。 */
    public PublicReportDetail detail(ReportListing listing, @Nullable ReportAuthor author) {
        return new PublicReportDetail(report.id(), listing, report.pinned(), report.verified(), report.published(),
                report.value(), report.recommendation(), report.text(), height, age, bodyType, similarity, services,
                report.anonymous(), author, weight, verification);
    }
}
