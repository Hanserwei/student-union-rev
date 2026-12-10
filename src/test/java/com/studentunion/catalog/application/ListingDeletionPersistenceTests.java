package com.studentunion.catalog.application;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.catalog.application.admin.listing.ListingDeletion;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaStorage;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@DisplayName("档案受控删除、级联及私有文件的提交边界")
class ListingDeletionPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    @TempDir
    static Path root;
    private static final CurrentUser ADMIN = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));

    @DynamicPropertySource
    static void privateRoot(DynamicPropertyRegistry properties) {
        properties.add("app.catalog.member-media-root", () -> root.toString());
    }

    @BeforeAll
    static void fixtures(@Autowired DataSource database) {
        new ResourceDatabasePopulator(new ClassPathResource("catalog/discovery.sql")).execute(database);
    }

    @Autowired
    JdbcClient jdbc;
    @Autowired
    ListingDeletion deletion;
    @Autowired
    MemberMediaStorage storage;
    @Autowired
    TransactionTemplate transactions;

    @Test
    @DisplayName("草稿档案提交删除时清空子项、专区选入与所有私有文件并保留操作快照")
    void commitsDeletion() throws IOException {
        UUID id = listing("H-P");
        UUID first = privateMedia(id);
        UUID second = jdbc.sql("""
                INSERT INTO listing_media(listing_id,access_level,media_type,private_thumbnail)
                VALUES (?,'MEMBER_ONLY','IMAGE',true) RETURNING id
                """).param(id).query(UUID.class).single();
        addOfferContactAndFavorite(id);
        List<Path> directories = List.of(writeFiles(first), writeFiles(second));

        transactions.executeWithoutResult(tx -> {
            deletion.delete(id, 0, null, "清理重复草稿", ADMIN);
            for (Path directory : directories) {
                assertThat(directory.resolve("original.png")).exists();
                assertThat(directory.resolve("thumbnail.png")).exists();
            }
        });

        for (Path directory : directories) {
            assertThat(directory).doesNotExist();
        }
        for (String table : List.of("listing_offer", "listing_contact", "listing_media", "listing_code_alias",
                "listing_tag",
                "collection_listing", "user_favorite")) {
            assertThat(jdbc.sql("SELECT count(*) FROM " + table + " WHERE listing_id=?")
                    .param(id).query(Long.class).single()).as(table).isZero();
        }
        assertThat(jdbc.sql("SELECT count(*) FROM listing WHERE id=?").param(id).query(Long.class).single()).isZero();
        assertThat(jdbc.sql("""
                SELECT reason FROM admin_audit_log WHERE target_id=? AND city_code='cd' AND action=?
                  AND detail_json->>'displayCode'='H-P' AND detail_json->>'version'='0'
                """)
                .params(id.toString(), CatalogAudit.LISTING_DELETED.code()).query(String.class).single())
                .isEqualTo("清理重复草稿");
    }

    @Test
    @DisplayName("外层事务回滚时恢复下架档案及媒体关联，原件和缩略图都保留")
    void rollbackKeepsFiles() throws IOException {
        UUID id = listing("H-U");
        UUID media = privateMedia(id);
        Path directory = writeFiles(media);

        transactions.executeWithoutResult(tx -> {
            deletion.delete(id, 0, new CityCode("cd"), "清理", ADMIN);
            tx.setRollbackOnly();
        });

        assertThat(privateMedia(id)).isEqualTo(media);
        assertThat(directory.resolve("original.png")).exists();
        assertThat(directory.resolve("thumbnail.png")).exists();
        assertNoDeletion(id);
    }

    @Test
    @DisplayName("关联体验报告阻止删除下架档案，媒体和历史关联全部保留")
    void reportPreventsDeletion() throws IOException {
        UUID id = listing("H-R");
        UUID media = privateMedia(id);
        Path directory = writeFiles(media);
        jdbc.sql("""
                INSERT INTO report(id,city_code,listing_id,experience_text,value_rating,recommendation_rating,age_bracket)
                VALUES (gen_random_uuid(),'cd',?,'这是至少十字的真实测试记录',3,3,'25-34')
                """).param(id).update();

        assertThatThrownBy(() -> deletion.delete(id, 0, null, "清理", ADMIN))
                .isInstanceOf(ConflictException.class).hasMessageContaining("体验报告");

        assertThat(privateMedia(id)).isEqualTo(media);
        assertThat(directory.resolve("original.png")).exists();
        assertThat(directory.resolve("thumbnail.png")).exists();
        assertNoDeletion(id);
    }

    @Test
    @DisplayName("公开档案必须先下架")
    void publishedListing() {
        UUID id = listing("A10");

        assertThatThrownBy(() -> deletion.delete(id, 0, null, "清理", ADMIN))
                .isInstanceOf(ConflictException.class).hasMessageContaining("先下架");
        assertNoDeletion(id);
    }

    @Test
    @DisplayName("指定异城时先检查归属，再判断版本或公开状态")
    void wrongCity() {
        UUID id = listing("A1");

        assertThatThrownBy(() -> deletion.delete(id, 20, new CityCode("cq"), "清理", ADMIN))
                .isInstanceOf(ResourceNotFoundException.class);
        assertNoDeletion(id);
    }

    @Test
    @DisplayName("删除等待并发修订提交后重新比较版本，过期操作不会覆盖新版本")
    void staleDeletion() {
        UUID id = listing("C3");
        var deletePid = new CompletableFuture<Integer>();

        try (ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor()) {
            CompletableFuture<Void> attempt = Objects.requireNonNull(transactions.execute(edit -> {
                jdbc.sql("UPDATE listing SET version=version+1 WHERE id=?").param(id).update();
                CompletableFuture<Void> pending = CompletableFuture
                        .runAsync(() -> transactions.executeWithoutResult(tx -> {
                            deletePid.complete(jdbc.sql("SELECT pg_backend_pid()").query(Integer.class).single());
                            deletion.delete(id, 0, null, "清理", ADMIN);
                        }), workers);
                // 确认删除连接已等待当前修订，确保覆盖同一事务重叠窗口。
                await().pollInSameThread().atMost(Duration.ofSeconds(10)).until(() -> deletePid.isDone() &&
                        jdbc.sql("SELECT pg_backend_pid()=ANY(pg_blocking_pids(?))").param(deletePid.join())
                                .query(Boolean.class).single());
                return pending;
            }));

            assertThatThrownBy(attempt::join).cause().isInstanceOf(ConflictException.class).hasMessageContaining("版本");
        }
        assertNoDeletion(id);
    }

    private void addOfferContactAndFavorite(UUID listing) {
        jdbc.sql("INSERT INTO listing_offer(listing_id,label,price_amount) VALUES (?,'档位',100)").param(listing)
                .update();
        jdbc.sql("INSERT INTO listing_contact(listing_id,channel,display_label) VALUES (?,'TELEGRAM','入口')")
                .param(listing).update();
        UUID member = jdbc.sql("""
                INSERT INTO user_account(id,username,display_name,invite_code,status)
                VALUES (gen_random_uuid(),'visitor','访客','TESTVISITOR','ACTIVE') RETURNING id
                """).query(UUID.class).single();
        jdbc.sql("INSERT INTO user_favorite(user_id,listing_id,city_code,created_at) VALUES (?,?,'cd',now())")
                .params(member, listing).update();
    }

    private UUID listing(String code) {
        return jdbc.sql("SELECT id FROM listing WHERE city_code='cd' AND display_code=?").param(code).query(UUID.class)
                .single();
    }

    private UUID privateMedia(UUID id) {
        return jdbc.sql("SELECT id FROM listing_media WHERE listing_id=? AND access_level='MEMBER_ONLY'")
                .param(id).query(UUID.class).single();
    }

    private Path writeFiles(UUID id) throws IOException {
        byte[] image = new ClassPathResource("media/valid.png").getContentAsByteArray();
        storage.write(id, "IMAGE", new ByteArrayInputStream(image), new ByteArrayInputStream(image));
        return root.resolve(id.toString());
    }

    private void assertNoDeletion(UUID id) {
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=? AND action=?")
                .params(id.toString(), CatalogAudit.LISTING_DELETED.code()).query(Long.class).single()).isZero();
    }
}
