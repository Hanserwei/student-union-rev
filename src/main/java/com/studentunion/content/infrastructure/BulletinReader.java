package com.studentunion.content.infrastructure;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.content.application.view.FaqView;
import com.studentunion.content.application.view.LinkView;
import com.studentunion.content.application.view.NoticeView;
import com.studentunion.shared.domain.CityCode;

/** 通知和 FAQ 的公开读模型，同时纳入全站记录与目标城市记录。 */
@Repository
public class BulletinReader {
    private static final String ACTIVE = """
            WHERE n.enabled AND (n.city_code IS NULL OR n.city_code = :city)
              AND n.starts_at <= :now AND (n.ends_at IS NULL OR n.ends_at > :now)
            """;
    private final JdbcClient jdbc;

    BulletinReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 在同一参考时刻批量取得通知及其链接，维持半开区间与编辑顺序。 */
    public List<NoticeView> active(CityCode city, Instant now) {
        Map<UUID, List<LinkView>> links = new HashMap<>();
        jdbc.sql("""
                SELECT n.id, l.label, l.url FROM site_notice n JOIN site_notice_link l ON l.notice_id = n.id
                """ + ACTIVE + " ORDER BY n.id, l.sort_order")
                .param("city", city.value()).param("now", Timestamp.from(now))
                .query(rs -> {
                    while (rs.next()) {
                        links.computeIfAbsent(rs.getObject("id", UUID.class), ignored -> new ArrayList<>())
                                .add(new LinkView(rs.getString("label"), rs.getString("url")));
                    }
                    return links;
                });

        return jdbc.sql("SELECT n.id, n.title, n.summary, n.content, n.starts_at, n.ends_at FROM site_notice n "
                        + ACTIVE + " ORDER BY n.sort_order, n.id")
                .param("city", city.value()).param("now", Timestamp.from(now))
                .query((rs, row) -> {
                    UUID id = rs.getObject("id", UUID.class);
                    @Nullable Timestamp end = rs.getTimestamp("ends_at");
                    return new NoticeView(id, rs.getString("title"), rs.getString("summary"), rs.getString("content"),
                            rs.getTimestamp("starts_at").toInstant(), end == null ? null : end.toInstant(),
                            List.copyOf(links.getOrDefault(id, List.of())));
                }).list();
    }

    /** 空白词表示全部；关键词按字面匹配，使输入的百分号和下划线仍具有普通字符语义。 */
    public List<FaqView> faqs(CityCode city, String keyword) {
        return jdbc.sql("""
                SELECT id, question, answer, sort_order, updated_at, category, keywords FROM faq_item
                WHERE publish_status = 'PUBLISHED' AND (city_code IS NULL OR city_code = :city)
                  AND (strpos(lower(question), lower(:keyword)) > 0 OR strpos(lower(answer), lower(:keyword)) > 0
                       OR strpos(lower(category), lower(:keyword)) > 0
                       OR EXISTS (SELECT 1 FROM unnest(keywords) AS k WHERE strpos(lower(k), lower(:keyword)) > 0))
                ORDER BY sort_order, id
                """).param("city", city.value()).param("keyword", keyword)
                .query((rs, row) -> new FaqView(rs.getObject("id", UUID.class), rs.getString("question"),
                        rs.getString("answer"), rs.getInt("sort_order"), rs.getTimestamp("updated_at").toInstant(),
                        rs.getString("category"), List.of((String[]) rs.getArray("keywords").getArray())))
                .list();
    }
}
