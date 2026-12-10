package com.studentunion.region.web.admin.batch;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.region.application.RegionAudit;
import com.studentunion.shared.batch.testsupport.AdminBatchHttp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Sql(statements = {
        "TRUNCATE city, admin_audit_log CASCADE",
        """
        INSERT INTO city(code,name,site_domain,enabled) VALUES
            ('cd','成都','cd.example.org',true),('cq','重庆','cq.example.org',true),
            ('used','已关联','used.example.org',false),('off','空站点','off.example.org',false);
        """,
        """
        INSERT INTO district(id,city_code,code,name,sort_order) VALUES
            (gen_random_uuid(),'cd','center','中心',8),(gen_random_uuid(),'cq','center','异城中心',30);
        """
})
@DisplayName("地区批量写入的城市范围、版本与外键")
class RegionBatchPersistenceTests extends AdminBatchHttp {
    private static final String CITIES = "regions/cities/";
    private static final String DISTRICTS = CITIES + "cd/districts/";

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("按城市代码启停时跳过版本过期的站点并审计成功项")
    void changesCityStatus(boolean enabled) throws Exception {
        jdbc.sql("UPDATE city SET enabled=? WHERE code IN ('cd','cq')").param(!enabled).update();
        ObjectNode fields = object("""
                {"items":[{"code":"cq","expectedVersion":9},{"code":"cd","expectedVersion":0}]}
                """).put("enabled", enabled);

        batch(CITIES + "batch-status", fields).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value("cq")).andExpect(jsonPath("$.items[1].id").value("cd"))
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].version").value(1));

        assertThat(jdbc.sql("SELECT code FROM city WHERE enabled=? AND version=1").param(enabled).query(String.class)
                .list())
                .containsExactly("cd");
        assertThat(jdbc.sql("SELECT city_code FROM admin_audit_log WHERE action=:action")
                .param("action", RegionAudit.CITY_STATUS_CHANGED.code()).query(String.class).list())
                .containsExactly("cd");
    }

    @Test
    @DisplayName("启用站点和存在专区外键的停用站点分别失败，空的停用站点可删除")
    void protectsCityReferences() throws Exception {
        jdbc.sql("INSERT INTO collection(city_code,slug,title,rule_mode) VALUES ('used','guide','导览','MANUAL')")
                .update();

        batch(CITIES + "batch-delete", object("""
                {"reason":"撤销空站","items":[{"code":"cd","expectedVersion":0},{"code":"used","expectedVersion":0},
                    {"code":"off","expectedVersion":0}]}
                """)).andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(1))
                .andExpect(jsonPath("$.items[0].detail").value(containsString("停用")))
                .andExpect(jsonPath("$.items[1].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].detail").value(containsString("关联业务数据")))
                .andExpect(jsonPath("$.items[2].status").value("SUCCEEDED"));

        assertThat(jdbc.sql("SELECT code FROM city ORDER BY code").query(String.class).list()).containsExactly("cd",
                "cq", "used");
        assertThat(jdbc.sql("SELECT target_id FROM admin_audit_log WHERE action=:action AND reason='撤销空站'")
                .param("action", RegionAudit.CITY_DELETED.code())
                .query(String.class).list()).containsExactly("off");
    }

    @Test
    @DisplayName("同城已有行政区编码冲突，新增行政区在路径城市内按顺序追加")
    void createsDistricts() throws Exception {
        batch(DISTRICTS + "batch-create", object("""
                {"items":[{"code":"east","name":"东区"},{"code":"center","name":"重名区"},{"code":"west","name":"西区","enabled":false}]}
                """)).andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(2))
                .andExpect(jsonPath("$.items[0].id").value("east")).andExpect(jsonPath("$.items[1].id").value("center"))
                .andExpect(jsonPath("$.items[2].id").value("west"))
                .andExpect(jsonPath("$.items[0].version").value(0))
                .andExpect(jsonPath("$.items[1].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[2].version").value(0));

        assertThat(jdbc.sql("""
                SELECT code FROM district WHERE city_code='cd' AND ((sort_order=9 AND enabled) OR (sort_order=10 AND NOT enabled))
                ORDER BY sort_order
                """).query(String.class).list()).containsExactly("east", "west");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("只启停路径城市的行政区，异城标识得到不存在明细")
    void scopesDistrictStatus(boolean enabled) throws Exception {
        UUID local = district("cd");
        UUID foreign = district("cq");
        jdbc.sql("UPDATE district SET enabled=?").param(!enabled).update();

        batch(DISTRICTS + "batch-status", json.createObjectNode().put("enabled", enabled),
                List.of(target(foreign), target(local)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].errorCode").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.items[1].version").value(1));

        assertThat(jdbc.sql("SELECT id FROM district WHERE enabled=? AND version=1 AND sort_order=8").param(enabled)
                .query(UUID.class).list()).containsExactly(local);
        assertThat(jdbc.sql("SELECT target_id FROM admin_audit_log WHERE action=:action AND city_code='cd'")
                .param("action", RegionAudit.DISTRICT_STATUS_CHANGED.code())
                .query(String.class).list()).containsExactly(local.toString());
    }

    @Test
    @DisplayName("档案引用保护停用行政区，同批无引用行政区仍可删除")
    void protectsDistrictReferences() throws Exception {
        UUID used = district("cd");
        jdbc.sql("UPDATE district SET enabled=false WHERE id=?").param(used).update();
        jdbc.sql("INSERT INTO listing(city_code,display_code,district_id,stage_name) VALUES ('cd','A1',?,'花名')")
                .param(used).update();
        UUID free = jdbc.sql("""
                INSERT INTO district(id,city_code,code,name,enabled) VALUES (gen_random_uuid(),'cd','free','待撤销',false) RETURNING id
                """).query(UUID.class).single();

        batch(DISTRICTS + "batch-delete", object("{\"reason\":\"合并行政区\"}"), List.of(target(used), target(free)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[0].detail").value(containsString("档案引用")))
                .andExpect(jsonPath("$.items[1].status").value("SUCCEEDED"));

        assertThat(district("cd")).isEqualTo(used);
        assertThat(jdbc.sql("SELECT target_id FROM admin_audit_log WHERE action=:action AND reason='合并行政区'")
                .param("action", RegionAudit.DISTRICT_DELETED.code())
                .query(String.class).list()).containsExactly(free.toString());
    }

    private UUID district(String city) {
        return jdbc.sql("SELECT id FROM district WHERE city_code=?").param(city).query(UUID.class).single();
    }
}
