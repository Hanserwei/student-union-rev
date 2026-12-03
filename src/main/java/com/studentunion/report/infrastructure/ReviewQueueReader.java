package com.studentunion.report.infrastructure;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.report.application.review.ReviewEventView;
import com.studentunion.report.application.review.ReviewQueueFilter;
import com.studentunion.report.application.review.ReviewStats;
import com.studentunion.report.application.view.ReviewQueueItem;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;

/** 授权城市的审核工作台投影；查询与计数共用筛选条件和事务快照。 */
@Repository
public class ReviewQueueReader {
    private final JdbcClient jdbc;

    ReviewQueueReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 按提交时间和稳定标识正序返回报告，所有状态与标志均为参数化值。 */
    public PageResult<ReviewQueueItem> list(CityCode city, ReviewQueueFilter filter, PageQuery page) {
        StringBuilder scope = new StringBuilder(" FROM report WHERE city_code = :city");
        Map<String, Object> params = new HashMap<>(Map.of("city", city.value()));
        if (filter.reviewStatus() != null) {
            scope.append(" AND review_status = :review");
            params.put("review", filter.reviewStatus().name());
        }
        if (filter.complianceStatus() != null) {
            scope.append(" AND compliance_status = :compliance");
            params.put("compliance", filter.complianceStatus().name());
        }
        if (filter.listingId() != null) {
            scope.append(" AND listing_id = :listing");
            params.put("listing", filter.listingId());
        }
        if (filter.hasEvidence() != null) {
            scope.append(" AND (evidence_count > 0) = :hasEvidence");
            params.put("hasEvidence", filter.hasEvidence());
        }
        if (filter.pinned() != null) {
            scope.append(" AND pinned = :pinned");
            params.put("pinned", filter.pinned());
        }

        long total = jdbc.sql("SELECT count(*)" + scope).params(params).query(Long.class).single();
        List<ReviewQueueItem> items = jdbc.sql("""
                SELECT id AS report_id, listing_id, left(experience_text, 120) AS excerpt, evidence_count, created_at,
                       review_status, compliance_status, pinned, version
                """ + scope + " ORDER BY created_at, id LIMIT :size OFFSET :offset")
                .params(params).param("size", page.size()).param("offset", page.offset()).query(ReviewQueueItem.class).list();
        return new PageResult<>(items, page, total);
    }

    /** 当日通过量取自决策流水，撤销时清空的发布时间不能充当历史工作量依据。 */
    public ReviewStats stats(CityCode city, Instant now) {
        Instant start = now.truncatedTo(ChronoUnit.DAYS);
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE review_status='PENDING_REVIEW') AS pending_count,
                       count(*) FILTER (WHERE review_status='PENDING_REVIEW' AND evidence_count > 0) AS pending_with_evidence_count,
                       (SELECT count(*) FROM report_review_event e JOIN report r ON r.id=e.report_id
                         WHERE r.city_code=:city AND e.decision='APPROVE'
                           AND e.occurred_at>=:start AND e.occurred_at<:end) AS approved_today_count,
                       count(*) FILTER (WHERE compliance_status='REVOKED') AS revoked_count
                  FROM report WHERE city_code=:city
                """).param("city", city.value()).param("start", Timestamp.from(start))
                .param("end", Timestamp.from(start.plus(1, ChronoUnit.DAYS))).query(ReviewStats.class).single();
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
