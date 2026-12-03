package com.studentunion.incentive.infrastructure.activity;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.application.activity.ActivityCard;
import com.studentunion.incentive.application.activity.ActivityDetail;
import com.studentunion.incentive.application.activity.ActivityQueries;
import com.studentunion.shared.domain.ExternalUrl;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 读取活动卡片与正文，详情和列表共享相同的发布与时间约束。 */
@Repository
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class ActivityReader implements ActivityQueries {
    private static final String VISIBLE = """
            FROM incentive_activity
            WHERE publish_status = 'PUBLISHED' AND starts_at <= :now AND :now < ends_at
            """;
    private static final String FIELDS = "SELECT id, title, summary, cover_url, starts_at, ends_at ";
    private final JdbcClient jdbc;
    private final Clock clock;

    ActivityReader(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** 列表与计数使用同一时刻，活动在截止瞬间移出。 */
    @Override
    public PageResult<ActivityCard> list(PageQuery page) {
        Timestamp now = Timestamp.from(clock.instant());
        long total = jdbc.sql("SELECT count(*) " + VISIBLE).param("now", now).query(Long.class).single();
        List<ActivityCard> cards = jdbc.sql(FIELDS + VISIBLE
                        + " ORDER BY sort_order, starts_at DESC, id LIMIT :size OFFSET :offset")
                .param("now", now).param("size", page.size()).param("offset", page.offset())
                .query((rs, row) -> card(rs)).list();
        return new PageResult<>(cards, page, total);
    }

    /**
     * 读取会员可见活动。
     * @throws ResourceNotFoundException 活动不存在、未发布或已超出有效期
     */
    @Override
    public ActivityDetail detail(UUID id) {
        return jdbc.sql(FIELDS + ", body " + VISIBLE + " AND id = :id")
                .param("now", Timestamp.from(clock.instant())).param("id", id)
                .query((rs, row) -> {
                    ActivityCard card = card(rs);
                    return new ActivityDetail(card.id(), card.title(), card.summary(), rs.getString("body"),
                            card.coverUrl(), card.startsAt(), card.endsAt());
                }).optional().orElseThrow(() -> new ResourceNotFoundException("活动不存在"));
    }

    private static ActivityCard card(ResultSet rs) throws SQLException {
        @Nullable String url = rs.getString("cover_url");
        return new ActivityCard(rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("summary"),
                url == null ? null : new ExternalUrl(url).value(), rs.getTimestamp("starts_at").toInstant(),
                rs.getTimestamp("ends_at").toInstant());
    }
}
