package com.studentunion.catalog.web.admin.listing;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.catalog.application.CatalogAudit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("档案运营的逐项事务与实拍清理")
class ListingBatchPersistenceTests extends ListingBatchHttp {
    @Test
    @DisplayName("同批待核验档案发布失败，随后已核验档案成功发布并单独留痕")
    void publishesVerifiedOnly() throws Exception {
        UUID pending = listing("H-P");
        UUID verified = listing("H-U");

        batch("listings/batch-publish", object("{\"cityCode\":\"cd\"}"), List.of(target(pending), target(verified)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(1))
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[0].detail").value(containsString("核验")))
                .andExpect(jsonPath("$.items[1].version").value(1));

        assertThat(jdbc.sql("SELECT publish_status FROM listing WHERE id=? AND version=0").param(pending)
                .query(String.class).single())
                .isEqualTo("DRAFT");
        assertThat(jdbc.sql("SELECT publish_status FROM listing WHERE id=? AND version=1").param(verified)
                .query(String.class).single())
                .isEqualTo("PUBLISHED");
        assertThat(jdbc.sql("SELECT target_id FROM admin_audit_log WHERE action=:action")
                .param("action", CatalogAudit.LISTING_PUBLISHED.code()).query(String.class).list())
                .containsExactly(verified.toString());
    }

    @Test
    @DisplayName("同批删除中被报告引用的档案保留两种文件，成功项提交后清理整个实拍目录")
    void deletesOnlyUnreferencedFiles() throws Exception {
        UUID blocked = listing("H-R");
        UUID draft = listing("H-P");
        Path preserved = writePhoto(memberPhoto(blocked));
        Path removed = writePhoto(memberPhoto(draft));
        jdbc.sql("""
                INSERT INTO report(id,city_code,listing_id,experience_text,value_rating,recommendation_rating,age_bracket)
                VALUES (gen_random_uuid(),'cd',?,'这是至少十字的真实测试记录',3,3,'25-34')
                """).param(blocked).update();

        batch("listings/batch-delete", object("{\"reason\":\"清理重复草稿\"}"), List.of(target(draft), target(blocked)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(1))
                .andExpect(jsonPath("$.items[0].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.items[0].version").value(nullValue()))
                .andExpect(jsonPath("$.items[1].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].detail").value(containsString("体验报告")));

        assertThat(removed).doesNotExist();
        assertThat(preserved.resolve("original.png")).exists();
        assertThat(preserved.resolve("thumbnail.png")).exists();
        assertThat(memberPhoto(blocked).toString()).isEqualTo(preserved.getFileName().toString());
        assertThat(jdbc.sql("SELECT id FROM listing WHERE id IN (?,?)").params(draft, blocked).query(UUID.class).list())
                .containsExactly(blocked);
        assertThat(jdbc.sql("SELECT target_id FROM admin_audit_log WHERE action=:action AND reason='清理重复草稿'")
                .param("action", CatalogAudit.LISTING_DELETED.code())
                .query(String.class).list()).containsExactly(draft.toString());
    }

    @Test
    @DisplayName("批量下架逐项存入统一理由并保留核验结论")
    void withdrawsWithReason() throws Exception {
        UUID id = listing("A1");
        batch("listings/batch-unpublish", object("{\"reason\":\"运营调整\"}"), List.of(target(id)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].version").value(1));

        assertThat(jdbc.sql("""
                SELECT reason FROM admin_audit_log WHERE target_id=? AND action=?
                    AND detail_json->>'publishStatus'='UNPUBLISHED' AND detail_json->>'complianceStatus'='VERIFIED'
                """)
                .params(id.toString(), CatalogAudit.LISTING_UNPUBLISHED.code()).query(String.class).single())
                .isEqualTo("运营调整");
    }

    @Test
    @DisplayName("营业状态对同城档案生效，异城项得到不存在明细")
    void scopesAvailability() throws Exception {
        UUID other = jdbc.sql("SELECT id FROM listing WHERE city_code='cq'").query(UUID.class).single();
        UUID local = listing("A1");

        batch("listings/batch-availability", object("{\"cityCode\":\"cd\",\"availabilityStatus\":\"UNKNOWN\"}"),
                List.of(target(other), target(local))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].errorCode").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.items[1].version").value(1));

        assertThat(jdbc.sql(
                "SELECT availability_status FROM listing WHERE id=? AND compliance_status='VERIFIED' AND version=1")
                .param(local).query(String.class).single()).isEqualTo("UNKNOWN");
    }
}
