package com.studentunion.catalog.application;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.catalog.application.admin.tag.TagAdminView;
import com.studentunion.catalog.application.admin.tag.TagAdministration;
import com.studentunion.catalog.application.admin.tag.TagFields;
import com.studentunion.catalog.application.admin.tag.TagGroupFields;
import com.studentunion.catalog.application.admin.tag.TagWriteResult;
import com.studentunion.catalog.infrastructure.admin.AdminTagReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@Sql("/catalog/discovery.sql")
@Transactional
@DisplayName("标签与分组的引用计数及删除约束")
class TagDeletionPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    private static final CurrentUser ADMIN = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    @Autowired
    TagAdministration commands;
    @Autowired
    AdminTagReader reader;
    @Autowired
    JdbcClient jdbc;

    @Test
    @DisplayName("同一标签在多个档案与专区中使用，两类引用分别计数")
    void countsIndependentReferences() {
        UUID tag = tagId("c");
        UUID collection = jdbc.sql("""
                INSERT INTO collection(city_code,slug,title,rule_mode) VALUES ('cd','also','第二专区','TAG_RULE')
                RETURNING id
                """).query(UUID.class).single();
        jdbc.sql("INSERT INTO collection_tag(collection_id,tag_id) VALUES (?,?)").params(collection, tag).update();

        assertThat(
                reader.groups().stream().flatMap(group -> group.tags().stream()).filter(item -> item.id().equals(tag)))
                .singleElement().satisfies(item -> {
                    assertThat(item.listingCount()).isEqualTo(7);
                    assertThat(item.collectionCount()).isEqualTo(2);
                });
    }

    @Test
    @DisplayName("标签仍被档案及专区引用时返回两项引用数")
    void usedTag() {
        UUID id = tagId("c");

        assertThatThrownBy(() -> commands.deleteTag(id, 0, "清理", ADMIN))
                .isInstanceOf(ConflictException.class).hasMessageContaining("7 个档案、1 个专区");
        assertNoDeletion(id);
    }

    @Test
    @DisplayName("未引用的标签可删除，审计保留字典编码与删除版本")
    void removesTag() {
        TagWriteResult group = emptyGroup();
        TagWriteResult tag = commands.createTag(new TagFields(group.id(), "tour", "游览", "", null, false, 0, true, null),
                ADMIN);

        commands.deleteTag(tag.id(), tag.version(), "重复标签", ADMIN);

        assertThat(reader.groups().stream().flatMap(g -> g.tags().stream()).map(TagAdminView::id))
                .doesNotContain(tag.id());
        assertThat(deletionCode(tag.id(), CatalogAudit.TAG_DELETED.code(), tag.version())).isEqualTo("tour");
    }

    @Test
    @DisplayName("存在标签的分组拒绝删除")
    void nonEmptyGroup() {
        UUID id = jdbc.sql("SELECT id FROM tag_group WHERE code='g1'").query(UUID.class).single();

        assertThatThrownBy(() -> commands.deleteGroup(id, 0, "清理", ADMIN))
                .isInstanceOf(ConflictException.class).hasMessageContaining("组内标签");
        assertNoDeletion(id);
    }

    @Test
    @DisplayName("空分组删除后可从审计追溯原编码")
    void removesGroup() {
        TagWriteResult group = emptyGroup();

        commands.deleteGroup(group.id(), group.version(), "重复分组", ADMIN);

        assertThat(jdbc.sql("SELECT count(*) FROM tag_group WHERE id=?").param(group.id()).query(Long.class).single())
                .isZero();
        assertThat(deletionCode(group.id(), CatalogAudit.TAG_GROUP_DELETED.code(), group.version())).isEqualTo("spare");
    }

    private UUID tagId(String code) {
        return jdbc.sql("SELECT id FROM tag WHERE code=?").param(code).query(UUID.class).single();
    }

    private TagWriteResult emptyGroup() {
        return commands.createGroup(new TagGroupFields("spare", "备用", true, 0, true, null), ADMIN);
    }

    private String deletionCode(UUID id, String action, long version) {
        return jdbc.sql("""
                SELECT detail_json->>'code' FROM admin_audit_log WHERE target_id=? AND action=?
                  AND (detail_json->>'version')::bigint=?
                """).params(id.toString(), action, version).query(String.class).single();
    }

    private void assertNoDeletion(UUID id) {
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=? AND action LIKE '%DELETED'")
                .param(id.toString()).query(Long.class).single()).isZero();
    }
}
