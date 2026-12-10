package com.studentunion.report.infrastructure;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.jdbc.JdbcListQuery;

/** 公开 SQL 使用同一审核可见条件，且不选择匿名用户身份、凭证明细或私有决策。 */
@Repository
public class PublicReportReader {
    private static final String VISIBLE = " FROM report WHERE review_status = 'APPROVED' AND compliance_status = 'VERIFIED' ";
    private static final String COLUMNS = """
            id, listing_id, pinned, has_verified_evidence, published_at, value_rating, recommendation_rating,
                   (anonymous OR author_user_id IS NULL) AS anonymous,
                   CASE WHEN NOT anonymous THEN author_user_id END AS visible_author
            """;
    private final JdbcClient jdbc;

    PublicReportReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 已核实档案可见后，在同一快照内取得报告总数和按置顶优先排序的页面。 */
    public PageResult<PublicSummaryRow> list(CityCode city, UUID listingId, PageQuery page) {
        String scope = VISIBLE + " AND city_code = :city AND listing_id = :listing";
        JdbcListQuery query = new JdbcListQuery(scope, "pinned DESC, published_at DESC, id DESC",
                sql -> jdbc.sql(sql).param("city", city.value()).param("listing", listingId));
        return query.readPage(COLUMNS + ", left(experience_text, 120) AS excerpt", page,
                (rs, row) -> PublicSummaryRow.read(rs));
    }

    /** 仅对同城已通过且合规有效的报告返回详情候选，包含用于核验的内部档案标识。 */
    public Optional<PublicDetailRow> detail(CityCode city, UUID reportId) {
        return jdbc.sql("SELECT " + COLUMNS + """
                    , experience_text AS excerpt, height_label, age_bracket, body_type_label, photo_similarity_label, service_items, weight_label,
                    verified_at, public_verifier_label
                    """ + VISIBLE + " AND city_code = :city AND id = :id")
                .param("city", city.value()).param("id", reportId).query((rs, n) -> PublicDetailRow.read(rs))
                .optional();
    }
}
