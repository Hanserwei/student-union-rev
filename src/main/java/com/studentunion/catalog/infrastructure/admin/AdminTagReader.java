package com.studentunion.catalog.infrastructure.admin;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.application.admin.tag.TagAdminView;
import com.studentunion.catalog.application.admin.tag.TagGroupAdminView;
import com.studentunion.catalog.application.admin.tag.TagReferences;

/** 两次有序批量读取在同一个快照内组装字典，空组和停用组也可运营。 */
@Repository
public class AdminTagReader {
    private final JdbcClient jdbc;

    AdminTagReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 返回分组及其下属标签，同序使用稳定的 UUID 打破平局。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<TagGroupAdminView> groups() {
        Map<UUID, List<TagAdminView>> tags = tags(null).stream().collect(Collectors.groupingBy(TagAdminView::groupId));
        return jdbc.sql("SELECT * FROM tag_group ORDER BY sort_order, id").query((row, index) -> {
            UUID id = row.getObject("id", UUID.class);
            return new TagGroupAdminView(id, row.getString("code"), row.getString("name"),
                    row.getBoolean("multi_select"),
                    row.getInt("sort_order"), row.getBoolean("enabled"), row.getLong("version"),
                    List.copyOf(tags.getOrDefault(id, List.of())));
        }).list();
    }

    /** 返回指定分组的全部标签及其使用量；空分组条件用于一次组装完整字典。 */
    public List<TagAdminView> tags(@Nullable UUID groupId) {
        String query = """
                SELECT t.id, t.group_id, t.code, t.name, t.description, t.support_note, t.quick_filter,
                       t.sort_order, t.enabled, t.version, coalesce(l.total, 0) AS listing_count,
                       coalesce(c.total, 0) AS collection_count
                FROM tag t
                LEFT JOIN (SELECT tag_id, count(*) AS total FROM listing_tag GROUP BY tag_id) l ON l.tag_id = t.id
                LEFT JOIN (SELECT tag_id, count(*) AS total FROM collection_tag GROUP BY tag_id) c ON c.tag_id = t.id
                """;
        String order = " ORDER BY t.sort_order, t.id";
        if (groupId == null) {
            return jdbc.sql(query + order).query(TagAdminView.class).list();
        }
        return jdbc.sql(query + " WHERE t.group_id = :groupId" + order).param("groupId", groupId)
                .query(TagAdminView.class).list();
    }

    /** 删除时只读取目标标签的关联。调用方锁住标签根行后，新的外键引用须等待其事务结束。 */
    public TagReferences references(UUID id) {
        return jdbc.sql("""
                SELECT (SELECT count(*) FROM listing_tag WHERE tag_id = :id) AS listing_count,
                       (SELECT count(*) FROM collection_tag WHERE tag_id = :id) AS collection_count
                """).param("id", id).query(TagReferences.class).single();
    }
}
