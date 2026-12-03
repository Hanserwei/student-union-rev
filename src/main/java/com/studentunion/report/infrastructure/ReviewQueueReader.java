package com.studentunion.report.infrastructure;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.report.application.view.ReviewQueueItem;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;

/** 按提交时间扫描已授权城市的待审队列，计数与分页由上层事务固定同一快照。 */
@Repository
public class ReviewQueueReader {
    private static final String SCOPE = " FROM report WHERE city_code=? AND review_status='PENDING_REVIEW'";
    private final JdbcClient jdbc;

    ReviewQueueReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 仅在用例核验审核人员城市授权后读取摘要。 */
    public PageResult<ReviewQueueItem> pending(CityCode city, PageQuery page) {
        long total = jdbc.sql("SELECT count(*)" + SCOPE).param(city.value()).query(Long.class).single();
        List<ReviewQueueItem> items = jdbc.sql("SELECT id AS report_id, listing_id, left(experience_text,120) AS excerpt,"
                        + " evidence_count, created_at" + SCOPE + " ORDER BY created_at, id LIMIT ? OFFSET ?")
                .params(city.value(), page.size(), page.offset()).query(ReviewQueueItem.class).list();
        return new PageResult<>(items, page, total);
    }
}
