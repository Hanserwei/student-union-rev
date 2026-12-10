package com.studentunion.catalog.web.admin.tag;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.batch.testsupport.AdminBatchHttp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Sql(statements = "TRUNCATE city, tag_group, admin_audit_log CASCADE")
@Sql("/catalog/discovery.sql")
@DisplayName("标签批量创建、更新及引用保护")
class TagBatchPersistenceTests extends AdminBatchHttp {
    @Test
    @DisplayName("低龄语义与全站已有编码独立失败，其他新标签按输入顺序追加并返回版本")
    void createsCompliantUniqueTags() throws Exception {
        UUID group = jdbc.sql("SELECT id FROM tag_group WHERE code='g1'").query(UUID.class).single();
        ObjectNode fields = object("""
                {"items":[{"code":"new-a","name":"导览","quickFilter":true,"enabled":false},
                          {"code":"invalid","name":"违规条目","description":"17岁"},
                          {"code":"quick","name":"重复条目"},{"code":"new-b","name":"路线"}]}
                """).put("groupId", group.toString());

        batch("tags/batch-create", fields).andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(2))
                .andExpect(jsonPath("$.items[0].id").value("new-a"))
                .andExpect(jsonPath("$.items[1].id").value("invalid"))
                .andExpect(jsonPath("$.items[2].id").value("quick")).andExpect(jsonPath("$.items[3].id").value("new-b"))
                .andExpect(jsonPath("$.items[0].version").value(0)).andExpect(jsonPath("$.items[3].version").value(0))
                .andExpect(jsonPath("$.items[1].errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.items[1].detail").value(containsString("未成年")))
                .andExpect(jsonPath("$.items[2].errorCode").value("CONFLICT"));

        assertThat(jdbc.sql("""
                SELECT code FROM tag WHERE group_id=? AND description='' AND
                ((sort_order=1 AND quick_filter AND NOT enabled) OR (sort_order=2 AND NOT quick_filter AND enabled))
                ORDER BY sort_order
                """).param(group).query(String.class).list()).containsExactly("new-a", "new-b");
        assertThat(jdbc.sql("SELECT count(*) FROM tag WHERE code='invalid'").query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE action=:action")
                .param("action", CatalogAudit.TAG_CREATED.code()).query(Integer.class).single()).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"enabled\":false} | false | true",
            "{\"quickFilter\":false} | true | false",
            "{\"enabled\":false,\"quickFilter\":false} | false | false"
    })
    @DisplayName("状态仅更新明确提供的布尔值，版本过期的标签独立失败")
    void updatesSelectedFlags(String flags, boolean enabled, boolean quickFilter) throws Exception {
        UUID id = tag("quick");
        UUID stale = tag("a");

        batch("tags/batch-status", object(flags), List.of(new VersionedTarget<>(stale, 9L), target(id)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].version").value(1));

        assertThat(jdbc.sql("SELECT id FROM tag WHERE enabled=? AND quick_filter=? AND version=1")
                .params(enabled, quickFilter).query(UUID.class).list()).containsExactly(id);
        ObjectNode expectedAudit = object(flags).put("version", 1);
        String detail = jdbc.sql("SELECT detail_json::text FROM admin_audit_log WHERE action=:action")
                .param("action", CatalogAudit.TAG_STATUS_CHANGED.code())
                .query(String.class).single();
        assertThat(json.readTree(detail)).isEqualTo(expectedAudit);
    }

    @Test
    @DisplayName("引用冲突回执列出档案和专区数量，无引用的标签仍可删除")
    void isolatesReferencedTag() throws Exception {
        UUID used = tag("c");
        UUID free = jdbc.sql(
                "INSERT INTO tag(group_id,code,name) SELECT id,'unused','可清理' FROM tag_group WHERE code='g1' RETURNING id")
                .query(UUID.class).single();

        batch("tags/batch-delete", object("{\"reason\":\"清理字典\"}"), List.of(target(used), target(free)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[0].detail").value(containsString("个档案、1 个专区")))
                .andExpect(jsonPath("$.items[1].status").value("SUCCEEDED"));

        assertThat(jdbc.sql("SELECT id FROM tag WHERE id IN (?,?)").params(used, free).query(UUID.class).list())
                .containsExactly(used);
        assertThat(jdbc.sql("SELECT target_id FROM admin_audit_log WHERE action=:action AND reason='清理字典'")
                .param("action", CatalogAudit.TAG_DELETED.code())
                .query(String.class).list()).containsExactly(free.toString());
    }

    private UUID tag(String code) {
        return jdbc.sql("SELECT id FROM tag WHERE code=?").param(code).query(UUID.class).single();
    }
}
