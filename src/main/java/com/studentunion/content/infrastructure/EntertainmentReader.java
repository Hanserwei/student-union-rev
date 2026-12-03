package com.studentunion.content.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.content.application.view.LinkView;
import com.studentunion.content.application.view.editorial.EntertainmentCard;
import com.studentunion.content.application.view.editorial.EntertainmentChannel;
import com.studentunion.content.application.view.editorial.EntertainmentDetail;
import com.studentunion.content.application.view.editorial.MediaView;
import com.studentunion.content.domain.EditorialText;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;
import com.studentunion.content.domain.entertainment.EntertainmentMediaType;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 分城娱乐栏目的读取适配器，精选与普通流使用完全相同的分类和可见性边界。 */
@Repository
public class EntertainmentReader {
    private static final String CARD = "SELECT id, category, title, summary, cover_url, featured, published_at ";
    private static final String VISIBLE = """
            FROM entertainment_post WHERE city_code = :city AND publish_status = 'PUBLISHED' AND published_at <= :now
            """;
    private static final String ORDER = " ORDER BY published_at DESC, id DESC";
    private final JdbcClient jdbc;

    EntertainmentReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 普通流单独分页，精选不会挤占页长或混入普通结果。 */
    public EntertainmentChannel channel(CityCode city, Instant now, @Nullable EntertainmentCategory category,
            PageQuery page) {
        Map<String, Object> scope = new HashMap<>(Map.of("city", city.value(), "now", Timestamp.from(now)));
        // 标签来自全城已发布内容，切换分类或翻页不会让其他分类从导航中消失。
        List<EntertainmentCategory> categories = jdbc.sql("SELECT DISTINCT category " + VISIBLE)
                .params(scope).query((rs, row) -> EntertainmentCategory.valueOf(rs.getString("category")))
                .list().stream().sorted().toList();
        String from = VISIBLE;
        if (category != null) {
            from += " AND category = :category";
            scope.put("category", category.name());
        }
        List<EntertainmentCard> featured = jdbc.sql(CARD + from + " AND featured" + ORDER).params(scope)
                .query((rs, row) -> card(rs)).list();
        String ordinary = from + " AND NOT featured";
        long total = jdbc.sql("SELECT count(*) " + ordinary).params(scope).query(Long.class).single();
        List<EntertainmentCard> items = jdbc.sql(CARD + ordinary + ORDER + " LIMIT :size OFFSET :offset")
                .params(scope).param("size", page.size()).param("offset", page.offset())
                .query((rs, row) -> card(rs)).list();
        return new EntertainmentChannel(featured, new PageResult<>(items, page, total), categories);
    }

    /** 在校验父文章可见性后读取其有序媒体和外部链接。 */
    public EntertainmentDetail detail(CityCode city, Instant now, UUID id) {
        return jdbc.sql(CARD + ", body " + VISIBLE + " AND id = :id")
                .param("city", city.value()).param("now", Timestamp.from(now)).param("id", id)
                .query((rs, row) -> {
                    EntertainmentCard card = card(rs);
                    return new EntertainmentDetail(id, card.category(), card.title(), card.summary(), card.coverUrl(),
                            card.featured(), card.publishedAt(), rs.getString("body"), media(id), links(id));
                }).optional().orElseThrow(() -> new ResourceNotFoundException("娱乐文章不存在"));
    }

    private List<MediaView> media(UUID id) {
        return jdbc.sql("""
                SELECT media_type, url, thumbnail_url FROM entertainment_media WHERE post_id = :id ORDER BY sort_order
                """).param("id", id)
                .query((rs, row) -> new MediaView(EntertainmentMediaType.valueOf(rs.getString("media_type")),
                        rs.getString("url"), rs.getString("thumbnail_url"))).list();
    }

    private List<LinkView> links(UUID id) {
        return jdbc.sql("SELECT label, url FROM entertainment_link WHERE post_id = :id ORDER BY sort_order")
                .param("id", id).query(LinkView.class).list();
    }

    private static EntertainmentCard card(ResultSet rs) throws SQLException {
        return new EntertainmentCard(rs.getObject("id", UUID.class),
                EntertainmentCategory.valueOf(rs.getString("category")), rs.getString("title"),
                rs.getString("summary"), EditorialText.optionalUrl(rs.getString("cover_url")),
                rs.getBoolean("featured"), rs.getTimestamp("published_at").toInstant());
    }
}
