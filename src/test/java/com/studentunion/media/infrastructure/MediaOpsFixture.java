package com.studentunion.media.infrastructure;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.media.ReviewEvidenceClaim;
import com.studentunion.media.ReviewEvidencePort;
import com.studentunion.media.application.ReviewEvidenceUpload;
import com.studentunion.media.application.ReviewEvidenceUploads;
import com.studentunion.media.domain.BinaryObjectStorage;
import com.studentunion.media.processing.EvidenceLifecycle;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** 独立容器、固定时钟与真实凭证样本，为后台读写验证提供稳定的队列、文件和审计数据。 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "app.media.lifecycle.enabled=false")
@ActiveProfiles("test")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
abstract class MediaOpsFixture {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    @TempDir static Path root;
    static final String BASE = "/api/v1/admin/media";
    static final Instant NOW = Instant.parse("2026-05-06T00:00:00Z");
    static final CityCode CD = new CityCode("cd");
    static final UUID ADMIN = UUID.randomUUID();
    static final String REASON = "{\"reason\":\"人工维护\"}";

    @Autowired MockMvc mvc;
    @Autowired ReviewEvidenceUploads uploads;
    @Autowired EvidenceLifecycle lifecycle;
    @Autowired ReviewEvidencePort evidences;
    @Autowired JdbcClient jdbc;
    @TestBean Clock clock;

    static Clock clock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry properties) {
        properties.add("app.media.private-evidence-root", () -> root.resolve("private").toString());
    }

    @BeforeEach
    void emptyTestQueues() {
        // 本类自有容器，隔离各用例的全站队列与拒绝计数；后台操作审计继续保持只追加。
        jdbc.sql("TRUNCATE media_processing_job, media_asset, report_evidence, media_access_audit_log").update();
    }

    ResultActions write(String suffix, String body) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");
        return read(post(BASE + suffix).cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    ResultActions read(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(user(ADMIN.toString()).roles(ActorRole.ADMIN.roleName())));
    }

    ReviewEvidenceUpload upload(CityCode city) throws IOException {
        try (InputStream input = Objects.requireNonNull(getClass().getResourceAsStream("/media/valid.png"))) {
            return uploads.upload(input, "fixed.png", "image/png", CurrentUser.guest(), city);
        }
    }

    void bind(ReviewEvidenceUpload asset) {
        evidences.bindToReport(UUID.randomUUID(), List.of(new ReviewEvidenceClaim(asset.assetId(), asset.claimToken())), null, CD);
    }

    void failJob(UUID jobId) {
        jdbc.sql("""
                UPDATE media_processing_job SET status='FAILED',attempts=max_attempts,last_error='/private/storage'
                WHERE id=?
                """).param(jobId).update();
        jdbc.sql("UPDATE media_asset SET processing_status='FAILED' WHERE id=(SELECT asset_id FROM media_processing_job WHERE id=?)")
                .param(jobId).update();
    }

    void expire(ReviewEvidenceUpload upload) {
        jdbc.sql("UPDATE media_asset SET retention_expires_at=? WHERE id=?")
                .params(Timestamp.from(NOW), upload.assetId()).update();
    }

    void ageOrphan(ReviewEvidenceUpload upload) {
        jdbc.sql("UPDATE media_asset SET created_at=? WHERE id=?")
                .params(Timestamp.from(NOW.minus(Duration.ofDays(1))), upload.assetId()).update();
    }

    UUID log(UUID asset, UUID report, String city, Instant at, boolean granted) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO media_access_audit_log(id,asset_id,report_id,actor_user_id,actor_roles,city_code,action,
                        granted,reason,trace_id,occurred_at)
                VALUES (?,?,?,?,ARRAY['ADMIN'],?,'READ_CONTENT',?,'核查结果',?,?)
                """).params(id, asset, report, ADMIN, city, granted, UUID.randomUUID().toString(), Timestamp.from(at)).update();
        return id;
    }

    long version(ReviewEvidenceUpload upload) {
        return jdbc.sql("SELECT version FROM media_asset WHERE id=?").param(upload.assetId()).query(Long.class).single();
    }

    UUID job(ReviewEvidenceUpload upload) {
        return jdbc.sql("SELECT id FROM media_processing_job WHERE asset_id=?").param(upload.assetId()).query(UUID.class).single();
    }

    Path original(ReviewEvidenceUpload upload) {
        return root.resolve("private").resolve(objectKey(upload));
    }

    Path preview(ReviewEvidenceUpload upload) {
        return root.resolve("private").resolve(BinaryObjectStorage.previewKey(objectKey(upload)));
    }

    private String objectKey(ReviewEvidenceUpload upload) {
        return jdbc.sql("SELECT object_key FROM media_asset WHERE id=?").param(upload.assetId()).query(String.class).single();
    }
}
