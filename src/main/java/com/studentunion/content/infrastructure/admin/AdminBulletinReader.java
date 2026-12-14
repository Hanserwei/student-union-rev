package com.studentunion.content.infrastructure.admin;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.content.application.admin.view.AdminFaq;
import com.studentunion.content.application.admin.view.AdminNotice;
import com.studentunion.content.application.admin.view.NoticeScope;
import com.studentunion.content.application.view.LinkView;
import com.studentunion.content.domain.PublishStatus;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 通知条及问答的编辑列表，包含正文和子项以支持直接修订。 */
@Repository
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminBulletinReader {
    private static final String NOTICE = """
            id, city_code, title, summary, content, starts_at, ends_at, enabled, sort_order, version,
            ARRAY(SELECT label FROM site_notice_link WHERE notice_id = site_notice.id ORDER BY sort_order) AS labels,
            ARRAY(SELECT url::text FROM site_notice_link WHERE notice_id = site_notice.id ORDER BY sort_order) AS urls
            """;
    private static final String FAQ = """
            id, city_code, question, answer, category, keywords, sort_order, publish_status, updated_at, version
            """;
    private final JdbcClient jdbc;
    private final Clock clock;

    AdminBulletinReader(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** 生效状态与公众端共用已启用且位于左闭右开时间窗的判定。 */
    public PageResult<AdminNotice> notices(NoticeScope scope, @Nullable String cityCode, @Nullable Boolean enabled,
            @Nullable Boolean activeNow, PageQuery page) {
        var query = new ContentPageQuery(jdbc, "site_notice", cityCode);
        if (scope == NoticeScope.GLOBAL)
            query.condition("city_code IS NULL");
        if (scope == NoticeScope.CITY)
            query.condition("city_code IS NOT NULL");
        query.equal("enabled", enabled);
        if (activeNow != null) {
            query.condition("(enabled AND starts_at <= :now AND (ends_at IS NULL OR :now < ends_at)) = :active");
            query.bind("now", Timestamp.from(clock.instant()));
            query.bind("active", activeNow);
        }
        return query.page(NOTICE, ContentListOrder.DISPLAY, page, this::mapNotice);
    }

    /** 按唯一标识读取编辑所需的正文、排序链接和版本，缺失时返回 404。 */
    public AdminNotice notice(UUID id) {
        return jdbc.sql("SELECT " + NOTICE + " FROM site_notice WHERE id = :id").param("id", id)
                .query(this::mapNotice).optional().orElseThrow(() -> new ResourceNotFoundException("通知条不存在"));
    }

    private AdminNotice mapNotice(ResultSet rs, int row) throws SQLException {
        Timestamp endsAt = rs.getTimestamp("ends_at");
        String[] labels = (String[]) rs.getArray("labels").getArray();
        String[] urls = (String[]) rs.getArray("urls").getArray();
        List<LinkView> links = new ArrayList<>(labels.length);
        for (int i = 0; i < labels.length; i++) {
            links.add(new LinkView(labels[i], urls[i]));
        }
        return new AdminNotice(rs.getObject("id", UUID.class), rs.getString("city_code"), rs.getString("title"),
                rs.getString("summary"), rs.getString("content"), rs.getTimestamp("starts_at").toInstant(),
                endsAt == null ? null : endsAt.toInstant(), rs.getBoolean("enabled"), rs.getInt("sort_order"),
                List.copyOf(links), rs.getLong("version"));
    }

    /** 模糊词按字面匹配问题、答案、分类及关键词，包括未发布问答。 */
    public PageResult<AdminFaq> faqs(@Nullable String cityCode, @Nullable String category,
            @Nullable PublishStatus status, @Nullable String q, PageQuery page) {
        var query = new ContentPageQuery(jdbc, "faq_item", cityCode);
        query.equal("category", category);
        query.equal("publish_status", status);
        query.search("concat_ws(' ', question, answer, category, array_to_string(keywords, ' '))", q);
        return query.page(FAQ, ContentListOrder.DISPLAY, page, this::mapFaq);
    }

    /** 按唯一标识读取任意发布状态的问答与当前编辑版本，缺失时返回 404。 */
    public AdminFaq faq(UUID id) {
        return jdbc.sql("SELECT " + FAQ + " FROM faq_item WHERE id = :id").param("id", id)
                .query(this::mapFaq).optional().orElseThrow(() -> new ResourceNotFoundException("问答不存在"));
    }

    private AdminFaq mapFaq(ResultSet rs, int row) throws SQLException {
        return new AdminFaq(rs.getObject("id", UUID.class), rs.getString("city_code"),
                rs.getString("question"), rs.getString("answer"), rs.getString("category"),
                List.of((String[]) rs.getArray("keywords").getArray()), rs.getInt("sort_order"),
                PublishStatus.valueOf(rs.getString("publish_status")), rs.getTimestamp("updated_at").toInstant(),
                rs.getLong("version"));
    }
}
