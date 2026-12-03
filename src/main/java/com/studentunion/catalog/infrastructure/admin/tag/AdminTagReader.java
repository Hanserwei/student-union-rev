package com.studentunion.catalog.infrastructure.admin.tag;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.application.admin.tag.TagAdminView;
import com.studentunion.catalog.application.admin.tag.TagGroupAdminView;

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
        Map<UUID, List<TagAdminView>> tags = jdbc.sql("""
                SELECT id, group_id, code, name, description, support_note, quick_filter, sort_order, enabled, version
                FROM tag ORDER BY sort_order, id
                """).query(TagAdminView.class).list().stream().collect(Collectors.groupingBy(TagAdminView::groupId));
        return jdbc.sql("SELECT * FROM tag_group ORDER BY sort_order, id").query((row, index) -> {
            UUID id = row.getObject("id", UUID.class);
            return new TagGroupAdminView(id, row.getString("code"), row.getString("name"), row.getBoolean("multi_select"),
                    row.getInt("sort_order"), row.getBoolean("enabled"), row.getLong("version"),
                    List.copyOf(tags.getOrDefault(id, List.of())));
        }).list();
    }
}
