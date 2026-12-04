package com.studentunion.report.infrastructure;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiFunction;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.ListingIdentitySummary;
import com.studentunion.catalog.ListingReferenceLookup;
import com.studentunion.report.application.admin.AdminReportRow;
import com.studentunion.report.application.admin.AdminReportStats;
import com.studentunion.report.application.review.ReviewEventView;
import com.studentunion.report.application.review.ReviewQueueFilter;
import com.studentunion.report.application.view.ReviewQueueItem;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;

/** 审核与运营工作台投影；报告、总数与档案标识从同一快照读取。 */
@Repository
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ReviewQueueReader {
    private final JdbcClient jdbc;
    private final ListingReferenceLookup listings;
    private final Clock clock;

    ReviewQueueReader(JdbcClient jdbc, ListingReferenceLookup listings, Clock clock) {
        this.jdbc = jdbc;
        this.listings = listings;
        this.clock = clock;
    }

    /** 保持审核待办的提交时间正序，城市由调用方的服务端授权决定。 */
    public PageResult<ReviewQueueItem> list(CityCode city, ReviewQueueFilter filter, PageQuery page) {
        return page(city, filter, page, "created_at, id", ReportWorkbenchRow::forReview);
    }

    /** 运营列表优先展示最近提交的报告；省略城市时汇集全站。 */
    public PageResult<AdminReportRow> adminList(@Nullable CityCode city, ReviewQueueFilter filter, PageQuery page) {
        return page(city, filter, page, "created_at DESC, id DESC", ReportWorkbenchRow::forAdmin);
    }

    /** 分页后仅批量读取本页档案。报告到档案的同城复合外键保证每条引用都存在。 */
    private <T> PageResult<T> page(@Nullable CityCode city, ReviewQueueFilter filter, PageQuery page, String order,
            BiFunction<ReportWorkbenchRow, ListingIdentitySummary, T> project) {
        Map<String, Object> params = new HashMap<>();
        StringBuilder scope = new StringBuilder(" FROM report WHERE true");
        equal(scope, params, "city_code", city == null ? null : city.value());
        equal(scope, params, "review_status", filter.reviewStatus());
        equal(scope, params, "compliance_status", filter.complianceStatus());
        equal(scope, params, "listing_id", filter.listingId());
        equal(scope, params, "pinned", filter.pinned());
        if (filter.hasEvidence() != null) {
            scope.append(" AND (evidence_count > 0) = :hasEvidence");
            params.put("hasEvidence", filter.hasEvidence());
        }
        long total = jdbc.sql("SELECT count(*)" + scope).params(params).query(Long.class).single();
        List<ReportWorkbenchRow> rows = jdbc.sql("""
                SELECT id AS report_id, listing_id, left(experience_text, 120) AS excerpt, evidence_count,
                       created_at, published_at, review_status, compliance_status, pinned, version, anonymous,
                       author_user_id IS NULL AS guest_submission
                """ + scope + " ORDER BY " + order + " LIMIT :size OFFSET :offset")
                .params(params).param("size", page.size()).param("offset", page.offset()).query(ReportWorkbenchRow.class).list();
        Map<UUID, ListingIdentitySummary> identities = listings.findIdentities(
                rows.stream().map(ReportWorkbenchRow::listingId).distinct().toList());
        List<T> items = rows.stream().map(row -> project.apply(row,
                Objects.requireNonNull(identities.get(row.listingId()), "报告引用的档案缺失"))).toList();
        return new PageResult<>(items, page, total);
    }

    private static void equal(StringBuilder scope, Map<String, Object> params, String column, @Nullable Object value) {
        if (value != null) {
            scope.append(" AND ").append(column).append(" = :").append(column);
            params.put(column, value instanceof Enum<?> status ? status.name() : value);
        }
    }

    /** 当日通过量取自 UTC 自然日的决策流水，后续撤销仍计入当天工作量。 */
    public AdminReportStats stats(@Nullable CityCode city) {
        Instant start = clock.instant().truncatedTo(ChronoUnit.DAYS);
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE review_status='PENDING_REVIEW') AS pending_count,
                       count(*) FILTER (WHERE review_status='PENDING_REVIEW' AND evidence_count > 0) AS pending_with_evidence_count,
                       count(*) FILTER (WHERE review_status='APPROVED') AS approved_count,
                       (SELECT count(*) FROM report_review_event e JOIN report r ON r.id=e.report_id
                         WHERE (CAST(:city AS text) IS NULL OR r.city_code=:city) AND e.decision='APPROVE'
                           AND e.occurred_at>=:start AND e.occurred_at<:end) AS approved_today_count,
                       count(*) FILTER (WHERE review_status='REJECTED') AS rejected_count,
                       count(*) FILTER (WHERE compliance_status='REVOKED') AS revoked_count
                  FROM report WHERE CAST(:city AS text) IS NULL OR city_code=:city
                """).param("city", city == null ? null : city.value()).param("start", Timestamp.from(start))
                .param("end", Timestamp.from(start.plus(1, ChronoUnit.DAYS))).query(AdminReportStats.class).single();
    }

    /** 同城目标校验通过后读取全部决策，时间相同的流水使用标识保证确定顺序。 */
    public List<ReviewEventView> events(CityCode city, UUID id) {
        return jdbc.sql("""
                SELECT e.id AS event_id, e.reviewer_user_id, e.decision, e.compliance_verified, e.evidence_verified,
                       e.authorized_media_bonus, e.reason, e.occurred_at
                  FROM report_review_event e JOIN report r ON r.id=e.report_id
                 WHERE r.city_code=:city AND r.id=:id ORDER BY e.occurred_at, e.id
                """).param("city", city.value()).param("id", id).query(ReviewEventView.class).list();
    }
}
