package com.studentunion.catalog.infrastructure.admin.listing;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.application.admin.listing.view.AdminListingFilter;
import com.studentunion.catalog.application.admin.listing.view.AdminListingRow;
import com.studentunion.catalog.application.admin.listing.view.AdminListingStats;
import com.studentunion.catalog.application.admin.listing.view.ListingReviewStats;
import com.studentunion.catalog.infrastructure.ListingKeyword;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.jdbc.JdbcListQuery;

/** 运营与审核队列共用筛选及分页逻辑，总数与列表来自同一个数据库快照。 */
@Repository
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminListingReader {
    private final JdbcClient jdbc;

    AdminListingReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 汇总显式城市下的档案及专区；省略城市时计入全站数据。 */
    public AdminListingStats adminStats(@Nullable CityCode city) {
        return jdbc.sql("""
                SELECT count(*) AS total_listings,
                       count(*) FILTER (WHERE publish_status = 'PUBLISHED') AS published_listings,
                       count(*) FILTER (WHERE publish_status = 'DRAFT') AS draft_listings,
                       count(*) FILTER (WHERE publish_status = 'UNPUBLISHED') AS unpublished_listings,
                       count(*) FILTER (WHERE compliance_status = 'PENDING') AS pending_compliance_listings,
                       count(*) FILTER (WHERE compliance_status = 'REVOKED') AS revoked_listings,
                       count(*) FILTER (WHERE availability_status = 'OPEN') AS open_availability_listings,
                       (SELECT count(*) FROM collection WHERE publish_status = 'PUBLISHED'
                          AND (CAST(:city AS text) IS NULL OR city_code = :city)) AS published_collections
                FROM listing WHERE CAST(:city AS text) IS NULL OR city_code = :city
                """).param("city", city == null ? null : city.value()).query(AdminListingStats.class).single();
    }

    /** 按显式条件查询所有状态，查询文本使用字面子串匹配。 */
    public PageResult<AdminListingRow> search(AdminListingFilter filter, PageQuery page) {
        JdbcListQuery query = filtered(filter);
        long total = query.count();
        String columns = """
                id, city_code, district_id, display_code, stage_name, landmark, availability_status,
                publish_status, compliance_status, modified_at, version
                """;
        List<AdminListingRow> rows = query.page(columns, page)
                .query((rs, i) -> new AdminListingRow(rs.getObject("id", UUID.class), rs.getString("city_code"),
                        rs.getObject("district_id", UUID.class), rs.getString("display_code"),
                        rs.getString("stage_name"),
                        rs.getString("landmark"), rs.getString("availability_status"), rs.getString("publish_status"),
                        rs.getString("compliance_status"), rs.getTimestamp("modified_at").toInstant(),
                        rs.getLong("version")))
                .list();
        return new PageResult<>(rows, page, total);
    }

    /** 管理摘要只选档案标识、花名、治理状态及版本，联系渠道和媒体资料由详情维护。 */
    public JdbcClient.StatementSpec export(AdminListingFilter filter, int limit) {
        return filtered(filter).first("""
                id, city_code, district_id, display_code, stage_name, availability_status, publish_status,
                compliance_status, modified_at AS modified_at_utc, version
                """, limit);
    }

    private JdbcListQuery filtered(AdminListingFilter filter) {
        Map<String, Object> parameters = new HashMap<>();
        StringBuilder where = new StringBuilder(" FROM listing WHERE true ");
        add(where, parameters, "city_code", filter.city() == null ? null : filter.city().value());
        add(where, parameters, "district_id", filter.districtId());
        add(where, parameters, "publish_status", filter.publishStatus());
        add(where, parameters, "compliance_status", filter.complianceStatus());
        add(where, parameters, "availability_status", filter.availabilityStatus());
        if (filter.q() != null) {
            where.append("""
                     AND (strpos(lower(display_code), lower(:q)) > 0 OR strpos(lower(stage_name), lower(:q)) > 0
                     OR strpos(lower(landmark), lower(:q)) > 0)
                    """);
            parameters.put("q", new ListingKeyword(filter.q()).value());
        }
        return new JdbcListQuery(where.toString(), "modified_at DESC, id DESC",
                sql -> jdbc.sql(sql).params(parameters));
    }

    private static void add(StringBuilder where, Map<String, Object> params, String column, @Nullable Object value) {
        if (value != null) {
            where.append(" AND ").append(column).append(" = :").append(column);
            params.put(column, value instanceof Enum<?> flag ? flag.name() : value);
        }
    }

    /** 一次校验整包替换涉及的标签；允许引用停用但仍保留的历史关联。 */
    public boolean allTagsExist(Set<UUID> ids) {
        return ids.isEmpty() || jdbc.sql("SELECT count(*) FROM tag WHERE id IN (:ids)").param("ids", ids)
                .query(Long.class).single() == ids.size();
    }

    /** 统计当前城市的待审、已核验未公开及已撤销档案。 */
    public ListingReviewStats stats(CityCode city) {
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE compliance_status = 'PENDING'),
                       count(*) FILTER (WHERE compliance_status = 'VERIFIED' AND publish_status <> 'PUBLISHED'),
                       count(*) FILTER (WHERE compliance_status = 'REVOKED')
                FROM listing WHERE city_code = :city
                """).param("city", city.value())
                .query((rs, i) -> new ListingReviewStats(rs.getLong(1), rs.getLong(2), rs.getLong(3))).single();
    }
}
