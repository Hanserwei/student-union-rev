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

import com.studentunion.content.application.admin.view.AdminEntertainmentCard;
import com.studentunion.content.application.admin.view.AdminEntertainmentDetail;
import com.studentunion.content.application.view.LinkView;
import com.studentunion.content.application.view.editorial.MediaView;
import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;
import com.studentunion.content.domain.entertainment.EntertainmentMediaType;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 娱乐文章后台分页及编辑详情使用同一快照，按稿件标识取得有序子项。 */
@Repository
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminEntertainmentReader {
    private static final String COLUMNS = """
            id, city_code, category, title, summary, cover_url, featured, publish_status, published_at, version
            """;
    private final JdbcClient jdbc;

    AdminEntertainmentReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 汇总指定范围内的草稿、已发布和下架条目，查询不传城市时覆盖全站。 */
    public PageResult<AdminEntertainmentCard> list(@Nullable String cityCode, @Nullable EntertainmentCategory category,
            @Nullable PublishStatus status, @Nullable Boolean featured, @Nullable String q, PageQuery page) {
        var query = new ContentPageQuery(jdbc, "entertainment_post", cityCode);
        query.equal("category", category);
        query.equal("publish_status", status);
        query.equal("featured", featured);
        query.search("concat_ws(' ', title, summary, body)", q);
        return query.page(COLUMNS, ContentListOrder.MODIFIED, page, (rs, row) -> card(rs));
    }

    /** 返回整包修订所需的正文、导航及并发版本，未找到稿件时返回 404。 */
    public AdminEntertainmentDetail detail(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + """
                , body FROM entertainment_post WHERE id = :id
                """)
                .param("id", id).query((rs, row) -> {
                    AdminEntertainmentCard card = card(rs);
                    return new AdminEntertainmentDetail(card.id(), card.cityCode(), card.category(), card.title(),
                            card.summary(),
                            card.coverUrl(), card.featured(), card.publishStatus(), card.publishedAt(), card.version(),
                            rs.getString("body"), media(id), links(id));
                }).optional().orElseThrow(() -> new ResourceNotFoundException("娱乐文章不存在"));
    }

    private static AdminEntertainmentCard card(ResultSet rs) throws SQLException {
        Timestamp published = rs.getTimestamp("published_at");
        return new AdminEntertainmentCard(rs.getObject("id", UUID.class), rs.getString("city_code"),
                EntertainmentCategory.valueOf(rs.getString("category")), rs.getString("title"), rs.getString("summary"),
                rs.getString("cover_url"), rs.getBoolean("featured"),
                PublishStatus.valueOf(rs.getString("publish_status")), published == null ? null : published.toInstant(),
                rs.getLong("version"));
    }

    private List<LinkView> links(UUID id) {
        return jdbc.sql("SELECT label, url FROM entertainment_link WHERE post_id = :id ORDER BY sort_order")
                .param("id", id).query(LinkView.class).list();
    }

    private List<MediaView> media(UUID id) {
        return jdbc.sql("""
                SELECT media_type, url, thumbnail_url FROM entertainment_media WHERE post_id = :id ORDER BY sort_order
                """).param("id", id)
                .query((rs, row) -> new MediaView(EntertainmentMediaType.valueOf(rs.getString("media_type")),
                        rs.getString("url"), rs.getString("thumbnail_url")))
                .list();
    }
}
