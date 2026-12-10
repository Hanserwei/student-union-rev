package com.studentunion.content.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.content.application.view.LinkView;
import com.studentunion.content.application.view.editorial.AnnouncementCard;
import com.studentunion.content.application.view.editorial.AnnouncementDetail;
import com.studentunion.content.domain.EditorialText;
import com.studentunion.content.domain.announcement.Announcement;
import com.studentunion.content.domain.announcement.AnnouncementCategory;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.JdbcListQuery;

/** 公告信息流与详情共用城市、发布状态和生效时间条件。 */
@Repository
public class AnnouncementReader {
    private static final String CARD = """
            id, category, title, summary, thumbnail_url, source_name, source_avatar_url,
                   pinned, pin_order, published_at
            """;
    private static final String VISIBLE = """
            FROM announcement WHERE publish_status = 'PUBLISHED' AND published_at <= :now
              AND (city_code IS NULL OR city_code = :city)
            """;
    private final JdbcClient jdbc;

    AnnouncementReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 置顶优先级先于发布时间；ID 最终裁决所有并列项，固定同一时刻的分页顺序。 */
    public PageResult<AnnouncementCard> feed(CityCode city, Instant now, PageQuery page) {
        Map<String, Object> scope = Map.of("city", city.value(), "now", Timestamp.from(now));
        JdbcListQuery query = new JdbcListQuery(VISIBLE, "pinned DESC, pin_order ASC, published_at DESC, id DESC",
                sql -> jdbc.sql(sql).params(scope));
        return query.readPage(CARD, page, (rs, row) -> card(rs, now));
    }

    /** 在公开父记录的快照内读取外链；其他城市、未发布和预约中的条目统一返回未找到。 */
    public AnnouncementDetail detail(CityCode city, Instant now, UUID id) {
        return jdbc
                .sql("SELECT " + CARD + ", cover_url, body, topics, referenced_listing_codes " + VISIBLE
                        + " AND id = :id")
                .param("city", city.value()).param("now", Timestamp.from(now)).param("id", id)
                .query((rs, row) -> {
                    AnnouncementCard card = card(rs, now);
                    return new AnnouncementDetail(
                            id,
                            card.category(),
                            card.title(),
                            card.summary(),
                            card.thumbnailUrl(),

                            card.sourceName(),
                            card.sourceAvatarUrl(),

                            card.pinned(),
                            card.pinOrder(),
                            card.publishedAt(),
                            card.isNew(),

                            PublicMediaUrl.optional(rs.getString("cover_url")),
                            rs.getString("body"),
                            List.of((String[]) rs.getArray("topics").getArray()),
                            List.of((String[]) rs.getArray("referenced_listing_codes").getArray()),
                            links(id));
                }).optional().orElseThrow(() -> new ResourceNotFoundException("公告不存在"));
    }

    private List<LinkView> links(UUID id) {
        return jdbc.sql("SELECT label, url FROM announcement_link WHERE announcement_id = :id ORDER BY sort_order")
                .param("id", id).query(LinkView.class).list();
    }

    private static AnnouncementCard card(ResultSet rs, Instant now) throws SQLException {
        Instant publishedAt = rs.getTimestamp("published_at").toInstant();
        return new AnnouncementCard(rs.getObject("id", UUID.class),
                AnnouncementCategory.valueOf(rs.getString("category")), rs.getString("title"), rs.getString("summary"),
                PublicMediaUrl.optional(rs.getString("thumbnail_url")), rs.getString("source_name"),
                EditorialText.optionalUrl(rs.getString("source_avatar_url")), rs.getBoolean("pinned"),
                rs.getInt("pin_order"), publishedAt, Announcement.isNew(publishedAt, now));
    }
}
