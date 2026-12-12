package com.studentunion.report.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.report.application.view.PublicReportDetail;
import com.studentunion.report.application.view.PublicVerification;
import com.studentunion.report.application.view.ReportAuthor;
import com.studentunion.report.application.view.ReportListing;

/**
 * 公开详情的 SQL 候选行，关联档案仍待应用层核验。
 *
 * @param report 已满足报告自身公开条件的候选行，仍须核验关联档案可见性
 * @param listingId 被评价档案的稳定标识，按报告所属城市核对归属
 * @param height 投稿人填写的身高描述，未提供时为空
 * @param age 投稿人填写的年龄段描述，未提供时为空
 * @param bodyType 投稿人填写的体型描述，未提供时为空
 * @param similarity 投稿人对照片相似度的描述，未提供时为空
 * @param services 报告中获准公开的服务项目文字，未填写时为空列表
 * @param weight 投稿人填写的体重描述，未提供时为空
 * @param verification 允许公开的核验时间与署名，不包含审核账号或私有凭证
 */
public record PublicDetailRow(
        PublicSummaryRow report,
        UUID listingId,
        @Nullable String height,
        @Nullable String age,
        @Nullable String bodyType,
        @Nullable String similarity,
        List<String> services,
        @Nullable String weight,
        PublicVerification verification) {
    static PublicDetailRow read(ResultSet rs) throws SQLException {
        Timestamp verifiedAt = rs.getTimestamp("verified_at");
        return new PublicDetailRow(PublicSummaryRow.read(rs), rs.getObject("listing_id", UUID.class),
                rs.getString("height_label"),
                rs.getString("age_bracket"), rs.getString("body_type_label"), rs.getString("photo_similarity_label"),
                List.of((String[]) rs.getArray("service_items").getArray()), rs.getString("weight_label"),
                new PublicVerification(verifiedAt == null ? null : verifiedAt.toInstant(),
                        rs.getString("public_verifier_label")));
    }

    /** 以已经核实可见的档案和白名单作者构造详情。 */
    public PublicReportDetail detail(ReportListing listing, @Nullable ReportAuthor author) {
        return new PublicReportDetail(
                report.id(),
                listing,
                report.pinned(),
                report.verified(),
                report.published(),

                report.value(),
                report.recommendation(),
                report.text(),

                height,
                age,
                bodyType,
                similarity,
                services,

                report.anonymous(),
                author,
                weight,

                verification);
    }
}
