package com.studentunion.catalog.web.admin.collection;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.context.jdbc.Sql;

import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.shared.batch.testsupport.AdminBatchHttp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Sql(statements = {
        "TRUNCATE city, admin_audit_log CASCADE",
        "INSERT INTO city(code,name,site_domain) VALUES ('cd','成都','cd.example.org'),('cq','重庆','cq.example.org')"
})
@DisplayName("专区批量运营的城市归属和发布状态")
class CollectionBatchPersistenceTests extends AdminBatchHttp {
    @ParameterizedTest
    @CsvSource({"publish,DRAFT,PUBLISHED", "unpublish,PUBLISHED,UNPUBLISHED"})
    @DisplayName("指定城市时异城专区失败，同城专区按版本上下架")
    void scopesPublication(String action, String initial, String expected) throws Exception {
        UUID local = collection("cd", initial);
        UUID other = collection("cq", initial);

        batch("collections/batch-" + action, object("{\"cityCode\":\"cd\"}"), List.of(target(other), target(local)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].errorCode").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.items[1].version").value(1));

        assertThat(jdbc.sql("SELECT id FROM collection WHERE publish_status=? AND version=1").param(expected)
                .query(UUID.class).list()).containsExactly(local);
        assertThat(jdbc.sql("SELECT target_id FROM admin_audit_log WHERE city_code='cd' AND action=?")
                .param("COLLECTION_" + expected).query(String.class).list()).containsExactly(local.toString());
    }

    @Test
    @DisplayName("展示中的专区拒绝删除，草稿及其审计独立提交")
    void deletesDraftOnly() throws Exception {
        UUID draft = collection("cd", "DRAFT");
        UUID live = collection("cq", "PUBLISHED");

        batch("collections/batch-delete", object("{\"reason\":\"清理专区\"}"), List.of(target(live), target(draft)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].status").value("SUCCEEDED"));

        assertThat(jdbc.sql("SELECT id FROM collection").query(UUID.class).list()).containsExactly(live);
        assertThat(jdbc.sql("SELECT reason FROM admin_audit_log WHERE action=? AND target_id=?")
                .params(CatalogAudit.COLLECTION_DELETED.code(), draft.toString()).query(String.class).single())
                .isEqualTo("清理专区");
    }

    private UUID collection(String city, String status) {
        return jdbc.sql(
                "INSERT INTO collection(city_code,slug,title,rule_mode,publish_status) VALUES (?,'guide','导览','MANUAL',?) RETURNING id")
                .params(city, status).query(UUID.class).single();
    }
}
