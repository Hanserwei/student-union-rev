package com.studentunion.catalog.web.admin.listing;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.catalog.application.admin.listing.ListingRealShots;
import com.studentunion.shared.security.CurrentUserResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("同档案批量删除实拍的原子提交")
class RealShotBatchPersistenceTests extends ListingBatchHttp {
    @Autowired
    ListingRealShots shots;
    @Autowired
    CurrentUserResolver actors;
    @Autowired
    TransactionTemplate transactions;

    @Test
    @DisplayName("两张实拍共用一个新版本和一条审计，提交后清理原件及缩略图")
    void removesEntireSelection() throws Exception {
        UUID id = listing("A1");
        UUID first = memberPhoto(id);
        UUID second = addPhoto(id);
        UUID keep = addPhoto(id);
        Path firstFiles = writePhoto(first);
        Path secondFiles = writePhoto(second);
        Path retained = writePhoto(keep);
        List<UUID> selected = List.of(second, first);

        batch(route(id), request("cd", 0, selected)).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1)).andExpect(jsonPath("$.publishStatus").value("UNPUBLISHED"))
                .andExpect(jsonPath("$.complianceStatus").value("PENDING"));

        assertThat(memberPhoto(id)).isEqualTo(keep);
        assertThat(retained.resolve("original.png")).exists();
        assertThat(retained.resolve("thumbnail.png")).exists();
        assertThat(firstFiles).doesNotExist();
        assertThat(secondFiles).doesNotExist();
        JsonNode audit = json.readTree(jdbc.sql("""
                SELECT detail_json::text FROM admin_audit_log WHERE target_id=? AND action=?
                """)
                .params(id.toString(), CatalogAudit.LISTING_REAL_SHOTS_REMOVED.code()).query(String.class).single());
        assertThat(audit.required("removedMediaIds").valueStream().map(JsonNode::asString))
                .containsExactly(second.toString(), first.toString());
        assertThat(audit.required("version").asInt()).isOne();
    }

    @ParameterizedTest
    @CsvSource({"cover,cd,0,404", "foreign,cd,0,404", "missing,cd,0,404", "member,cd,9,409", "member,cq,0,404"})
    @DisplayName("任一媒体不属本档案、显式异城或版本过期均保留全部文件、核验及版本")
    void rejectsEntireSelection(String selection, String city, int version, int expectedStatus) throws Exception {
        UUID id = listing("A1");
        UUID first = memberPhoto(id);
        UUID next = switch (selection) {
            case "cover" -> jdbc.sql("SELECT id FROM listing_media WHERE listing_id=? AND access_level='PUBLIC'")
                    .param(id).query(UUID.class).single();
            case "foreign" -> memberPhoto(listing("H-P"));
            case "member" -> addPhoto(id);
            default -> UUID.randomUUID();
        };
        Path files = writePhoto(first);

        batch(route(id), request(city, version, List.of(first, next))).andExpect(status().is(expectedStatus));

        assertUnchanged(id, first, files);
    }

    @Test
    @DisplayName("保存并写审计后事务回滚，数据库恢复且两种文件在提交前后均保留")
    void rollbackKeepsFiles() throws Exception {
        UUID id = listing("A1");
        UUID first = memberPhoto(id);
        UUID second = addPhoto(id);
        Path files = writePhoto(first);
        Path secondFiles = writePhoto(second);

        transactions.executeWithoutResult(tx -> {
            shots.removeBatch(id, 0, List.of(first, second), null, actors.resolve());
            assertThat(files.resolve("original.png")).exists();
            assertThat(secondFiles.resolve("thumbnail.png")).exists();
            tx.setRollbackOnly();
        });

        assertUnchanged(id, first, files);
        assertThat(secondFiles.resolve("original.png")).exists();
        assertThat(secondFiles.resolve("thumbnail.png")).exists();
    }

    private void assertUnchanged(UUID id, UUID first, Path files) {
        assertThat(jdbc.sql("""
                SELECT media.id FROM listing_media media JOIN listing l ON l.id=media.listing_id
                WHERE l.id=? AND media.id=? AND l.version=0 AND l.compliance_status='VERIFIED' AND l.publish_status='PUBLISHED'
                """).params(id, first).query(UUID.class).list()).containsExactly(first);
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=?")
                .param(id.toString()).query(Integer.class).single()).isZero();
        assertThat(files.resolve("original.png")).exists();
        assertThat(files.resolve("thumbnail.png")).exists();
    }

    private UUID addPhoto(UUID id) {
        return jdbc.sql("""
                INSERT INTO listing_media(listing_id,access_level,media_type,private_thumbnail)
                VALUES (?,'MEMBER_ONLY','IMAGE',true) RETURNING id
                """).param(id).query(UUID.class).single();
    }

    private String route(UUID listing) {
        return "listings/" + listing + "/real-shots/batch-delete";
    }

    private ObjectNode request(String city, int version, List<UUID> ids) {
        ObjectNode fields = json.createObjectNode().put("cityCode", city).put("expectedVersion", version);
        return fields.set("mediaIds", json.valueToTree(ids));
    }
}
