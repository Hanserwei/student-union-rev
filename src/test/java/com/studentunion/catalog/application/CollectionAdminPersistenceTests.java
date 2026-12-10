package com.studentunion.catalog.application;

import java.util.List;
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

import com.studentunion.catalog.application.admin.collection.AdminCollectionDetail;
import com.studentunion.catalog.application.admin.collection.AdminCollectionRow;
import com.studentunion.catalog.application.admin.collection.CollectionAdministration;
import com.studentunion.catalog.application.admin.collection.CollectionPresentation;
import com.studentunion.catalog.application.admin.collection.CollectionRevision;
import com.studentunion.catalog.application.admin.collection.CollectionSelection;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.collection.RuleMode;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Sql("/catalog/discovery.sql")
@Transactional
@DisplayName("专区后台规则与同城复合外键的 PostgreSQL 闭环")
class CollectionAdminPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    private static final CityCode CD = new CityCode("cd");
    private static final CurrentUser ADMIN = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    private static final UUID LOCAL = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_CITY = UUID.fromString("20000000-0000-0000-0000-000000000009");
    private static final UUID TAG = UUID.fromString("30000000-0000-0000-0000-000000000001");

    @Autowired
    CollectionAdministration collections;
    @Autowired
    JdbcClient jdbc;

    @Test
    @DisplayName("整包写入、发布和撤下均保留真实成员关系，审计与版本连续")
    void publishLifecycle() {
        var selection = new CollectionSelection(LOCAL, 1);
        CollectionRevision edit = revision("guide", selection);
        AdminCollectionDetail created = collections.create(edit, null, ADMIN);
        assertThat(created.publishStatus()).isEqualTo(PublishStatus.DRAFT);
        assertThat(created.tagIds()).containsExactly(TAG);
        assertThat(created.manualListings()).containsExactly(selection);

        AdminCollectionDetail updated = collections.update(created.id(), created.version(),
                revision("visits", selection), ADMIN);
        AdminCollectionDetail published = collections.setPublished(created.id(), updated.version(), true, "cd", ADMIN);
        assertThat(published.slug()).isEqualTo("visits");
        assertThat(collections.list(CD, PublishStatus.PUBLISHED, PageQuery.of(0)).items())
                .extracting(AdminCollectionRow::id).contains(created.id());

        AdminCollectionDetail withdrawn = collections.setPublished(created.id(), published.version(), false, null,
                ADMIN);
        assertThat(withdrawn.publishStatus()).isEqualTo(PublishStatus.UNPUBLISHED);
        assertThat(withdrawn.version()).isEqualTo(created.version() + 3);
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_type=? AND target_id=?")
                .params(CatalogAudit.COLLECTION.type(), created.id().toString()).query(Long.class).single())
                .isEqualTo(4);
    }

    @Test
    @DisplayName("跨城手工选入被识别为输入错误，数据库没有产生专区或审计")
    void rejectForeignListing() {
        var selection = new CollectionSelection(OTHER_CITY, 0);

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> collections.create(revision("invalid", selection), null, ADMIN));
        assertThat(jdbc.sql("SELECT count(*) FROM collection WHERE slug='invalid'").query(Long.class).single())
                .isZero();
    }

    @Test
    @DisplayName("新专区拒绝非零已读版本")
    void rejectsVersionForMissingCollection() {
        CollectionRevision edit = revision("new", new CollectionSelection(LOCAL, 1));

        assertThatExceptionOfType(ConflictException.class).isThrownBy(() -> collections.create(edit, 2L, ADMIN));
    }

    @Test
    @DisplayName("显式指定异城时无法发布路径所指的专区")
    void rejectWrongCityAtPublication() {
        AdminCollectionDetail created = collections.create(revision("guide", new CollectionSelection(LOCAL, 1)), 0L,
                ADMIN);

        assertThatExceptionOfType(ResourceNotFoundException.class)
                .isThrownBy(() -> collections.setPublished(created.id(), created.version(), true, "cq", ADMIN));
    }

    private CollectionRevision revision(String slug, CollectionSelection selection) {
        return CollectionRevision.from(CD.value(), new CollectionPresentation(slug, "场地指引", "本城成员", null, 0),
                RuleMode.HYBRID, Set.of(TAG), List.of(selection));
    }

    @Test
    @DisplayName("草稿专区删除时同时移除标签和选入关系，审计保留原公开路径")
    void deletesDraftCollection() {
        AdminCollectionDetail draft = collections.create(revision("temporary", new CollectionSelection(LOCAL, 1)), null,
                ADMIN);

        collections.delete(draft.id(), draft.version(), CD, "重复专区", ADMIN);

        for (String sql : List.of("SELECT count(*) FROM collection WHERE id=?",
                "SELECT count(*) FROM collection_tag WHERE collection_id=?",
                "SELECT count(*) FROM collection_listing WHERE collection_id=?")) {
            assertThat(jdbc.sql(sql).param(draft.id()).query(Long.class).single()).as(sql).isZero();
        }
        assertThat(jdbc.sql("""
                SELECT reason FROM admin_audit_log WHERE target_id=? AND city_code='cd' AND action=?
                  AND detail_json->>'slug'='temporary' AND detail_json->>'publishStatus'='DRAFT'
                """)
                .params(draft.id().toString(), CatalogAudit.COLLECTION_DELETED.code()).query(String.class).single())
                .isEqualTo("重复专区");
    }

    @Test
    @DisplayName("正在发布的专区不能删除，也不会产生成功审计")
    void rejectsPublishedCollection() {
        UUID id = jdbc.sql("SELECT id FROM collection WHERE slug='mixed'").query(UUID.class).single();

        assertThatExceptionOfType(ConflictException.class)
                .isThrownBy(() -> collections.delete(id, 0, null, "清理", ADMIN))
                .withMessageContaining("下架");
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=? AND action=?")
                .params(id.toString(), CatalogAudit.COLLECTION_DELETED.code()).query(Long.class).single()).isZero();
    }
}
