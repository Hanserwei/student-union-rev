package com.studentunion.content.infrastructure.admin;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.content.application.admin.view.AdminAnnouncementCard;
import com.studentunion.content.application.admin.view.AdminAnnouncementDetail;
import com.studentunion.content.application.view.LinkView;
import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.announcement.AnnouncementCategory;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 公告后台分页及编辑详情使用同一快照，按稿件标识取得有序子项。 */
@Repository
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminAnnouncementReader {
    private static final String COLUMNS = """
            id, city_code, category, title, summary, thumbnail_url, source_name, source_avatar_url,
            pinned, pin_order, publish_status, published_at, version
            """;
    private final JdbcClient jdbc;

    AdminAnnouncementReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 汇总指定范围内的草稿、已发布和下架条目，查询不传城市时覆盖全站。 */
    public PageResult<AdminAnnouncementCard> list(@Nullable String cityCode, @Nullable AnnouncementCategory category,
            @Nullable PublishStatus status, @Nullable Boolean pinned, @Nullable String q, PageQuery page) {
        var query = new ContentPageQuery(jdbc, "announcement", cityCode);
        query.equal("category", category);
        query.equal("publish_status", status);
        query.equal("pinned", pinned);
        query.search("concat_ws(' ', title, summary, body)", q);
        return query.page(COLUMNS, ContentListOrder.PINNED, page, (rs, row) -> card(rs));
    }

    /** 返回整包修订所需的正文、导航及并发版本，未找到稿件时返回 404。 */
    public AdminAnnouncementDetail detail(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + """
                , cover_url, body, topics, referenced_listing_codes FROM announcement WHERE id = :id
                """)
                .param("id", id).query((rs, row) -> {
                    AdminAnnouncementCard card = card(rs);
                    return new AdminAnnouncementDetail(
                            card.id(),
                            card.cityCode(),
                            card.category(),

                            card.title(),
                            card.summary(),
                            card.thumbnailUrl(),
                            card.sourceName(),
                            card.sourceAvatarUrl(),

                            card.pinned(),
                            card.pinOrder(),
                            card.publishStatus(),
                            card.publishedAt(),
                            card.version(),

                            rs.getString("body"),
                            rs.getString("cover_url"),
                            List.of((String[]) rs.getArray("topics").getArray()),
                            List.of((String[]) rs.getArray("referenced_listing_codes").getArray()),
                            links(id));
                }).optional().orElseThrow(() -> new ResourceNotFoundException("公告不存在"));
    }

    private static AdminAnnouncementCard card(ResultSet rs) throws SQLException {
        Timestamp published = rs.getTimestamp("published_at");
        return new AdminAnnouncementCard(rs.getObject("id", UUID.class), rs.getString("city_code"),
                AnnouncementCategory.valueOf(rs.getString("category")), rs.getString("title"), rs.getString("summary"),
                rs.getString("thumbnail_url"), rs.getString("source_name"), rs.getString("source_avatar_url"),
                rs.getBoolean("pinned"), rs.getInt("pin_order"),
                PublishStatus.valueOf(rs.getString("publish_status")), published == null ? null : published.toInstant(),
                rs.getLong("version"));
    }

    private List<LinkView> links(UUID id) {
        return jdbc.sql("SELECT label, url FROM announcement_link WHERE announcement_id = :id ORDER BY sort_order")
                .param("id", id).query(LinkView.class).list();
    }
}
