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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.catalog.application.admin.tag.TagAdministration;
import com.studentunion.catalog.application.admin.tag.TagFields;
import com.studentunion.catalog.application.admin.tag.TagGroupFields;
import com.studentunion.catalog.application.admin.tag.TagWriteResult;
import com.studentunion.catalog.infrastructure.admin.tag.AdminTagReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@DirtiesContext
@DisplayName("全站标签运营字典")
class TagAdminPersistenceTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
    private static final CurrentUser ADMIN = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    @Autowired TagAdministration commands;
    @Autowired AdminTagReader reads;
    @Autowired JdbcClient jdbc;

    @Test
    @DisplayName("历史违规文案可通过一次完整修订改为合规标签")
    void correctLegacyLabel() {
        UUID group = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO tag_group (id, code, name) VALUES (?, 'archive', '旧字典')").param(group).update();
        jdbc.sql("INSERT INTO tag (id, group_id, code, name) VALUES (?, ?, 'legacy', '未成年')")
                .params(id, group).update();
        TagFields correction = new TagFields(group, "adult", "成年导览", "", null, false, 0, true, 0L);
        commands.reviseTag(id, correction, 0, ADMIN);
        assertThat(jdbc.sql("SELECT name FROM tag WHERE id=?").param(id).query(String.class).single()).isEqualTo("成年导览");
    }

    @Test
    @DisplayName("停用分组内仍可编辑标签，旧版本被拒绝且不会覆盖新名称")
    void editDisabledTags() {
        TagWriteResult group = commands.createGroup(new TagGroupFields("guide", "导览", true, 0, false, null), ADMIN);
        TagWriteResult tag = commands.createTag(new TagFields(group.id(), "visit", "参观", "", null, false, 2, false, null), ADMIN);
        TagFields newFields = new TagFields(group.id(), "visit", "参观导览", "", null, true, 1, false, tag.version());
        commands.reviseTag(tag.id(), newFields, tag.version(), ADMIN);

        assertThatThrownBy(() -> commands.reviseTag(tag.id(), newFields, tag.version(), ADMIN)).isInstanceOf(ConflictException.class);
        assertThat(reads.groups()).filteredOn(row -> row.id().equals(group.id())).singleElement().satisfies(row -> {
            assertThat(row.enabled()).isFalse();
            assertThat(row.tags()).singleElement().satisfies(item -> {
                assertThat(item.name()).isEqualTo("参观导览");
                assertThat(item.version()).isEqualTo(tag.version() + 1);
            });
        });
    }
}
