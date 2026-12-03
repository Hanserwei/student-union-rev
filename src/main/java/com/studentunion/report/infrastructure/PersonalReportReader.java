package com.studentunion.report.infrastructure;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;

/** 个人 SQL 的计数和投影都以同一个站内作者标识限制范围。 */
@Repository
public class PersonalReportReader {
    private final JdbcClient jdbc;

    PersonalReportReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 读取作者本人的记录，按提交时间和稳定标识降序排列。 */
    public PageResult<PersonalReportRow> list(UUID author, PageQuery page) {
        long total = jdbc.sql("SELECT count(*) FROM report WHERE author_user_id = :author")
                .param("author", author).query(Long.class).single();
        List<PersonalReportRow> rows = jdbc.sql("""
                SELECT id, listing_id, value_rating, recommendation_rating, left(experience_text, 120) AS excerpt,
                       anonymous, evidence_count, review_status,
                       CASE WHEN review_status = 'REJECTED' THEN rejection_reason END AS feedback, created_at, published_at
                FROM report WHERE author_user_id = :author ORDER BY created_at DESC, id DESC LIMIT :size OFFSET :offset
                """).param("author", author).param("size", page.size()).param("offset", page.offset())
                .query((rs, n) -> PersonalReportRow.read(rs)).list();
        return new PageResult<>(rows, page, total);
    }
}
