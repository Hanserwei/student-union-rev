package com.studentunion.media.infrastructure;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.media.ReviewEvidenceClaim;
import com.studentunion.media.ReviewEvidencePort;
import com.studentunion.media.ReviewEvidenceSummary;
import com.studentunion.media.application.ReviewEvidenceUpload;
import com.studentunion.media.application.ReviewEvidenceUploads;
import com.studentunion.media.domain.BinaryObjectStorage;
import com.studentunion.media.processing.EvidenceLifecycle;
import com.studentunion.media.processing.ReviewPreviewReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.OpaqueTokens;
import com.studentunion.shared.security.ReviewerCityFixture;
import com.studentunion.shared.web.trace.RequestIdFilter;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "app.media.lifecycle.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "test"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@DisplayName("私有审核凭证存储、归属与访问审计")
class MediaIsolationPersistenceTests {

    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    @TempDir static Path temp;
    private static final CityCode CD = new CityCode("cd");
    private static final UUID REVIEWER_ID = UUID.randomUUID();

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry properties) {
        properties.add("app.media.private-evidence-root", () -> temp.resolve("private").toString());
    }

    @BeforeEach
    void enableReviewSite() {
        jdbc.sql("INSERT INTO city (code, name, site_domain) VALUES ('cd', '成都', 'cd.example.org') ON CONFLICT DO NOTHING").update();
        ReviewerCityFixture.grant(jdbc, REVIEWER_ID, CD);
    }

    @Autowired MockMvc mvc;
    @Autowired ReviewEvidenceUploads uploads;
    @Autowired ReviewEvidencePort evidences;
    @Autowired EvidenceLifecycle lifecycle;
    @Autowired ReviewPreviewReader previews;
    @Autowired JdbcClient jdbc;
    @Autowired TransactionTemplate transactions;

    @Test
    @DisplayName("上传对象进入独立目录，仅保存令牌指纹，并登记待处理任务")
    void privateUpload() throws Exception {
        ReviewEvidenceUpload upload = upload(CurrentUser.guest());

        String key = objectKey(upload);
        assertThat(key).matches("[0-9]{4}/[0-9]{2}/[0-9a-f-]{36}\\.png");
        assertThat(temp.resolve("private").resolve(key)).isRegularFile();
        assertThat(jdbc.sql("""
                SELECT claim_token_hash FROM media_asset WHERE id = :id
                  AND storage_scope = 'private-review-evidence' AND access_level = 'PRIVATE_REVIEW_EVIDENCE'
                """).param("id", upload.assetId()).query(String.class).single())
                .isEqualTo(OpaqueTokens.hash(upload.claimToken()));
        assertThat(jdbc.sql("SELECT status FROM media_processing_job WHERE asset_id = :id")
                .param("id", upload.assetId()).query(String.class).single()).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("外层事务回滚同步清理私有文件")
    void removesRolledBackObject() {
        Path path = transactions.execute(tx -> {
            try {
                ReviewEvidenceUpload upload = upload(CurrentUser.guest());
                Path file = temp.resolve("private").resolve(objectKey(upload));
                assertThat(file).isRegularFile();
                tx.setRollbackOnly();
                return file;
            } catch (IOException exception) {
                throw new AssertionError(exception);
            }
        });

        assertThat(path).doesNotExist();
    }

    @Test
    @DisplayName("错误认领令牌被拒绝且不消耗原始令牌")
    void forgedClaim() throws Exception {
        ReviewEvidenceUpload upload = upload(CurrentUser.guest());
        UUID report = UUID.randomUUID();

        assertThatThrownBy(() -> evidences.bindToReport(report,
                List.of(new ReviewEvidenceClaim(upload.assetId(), "incorrect")), null, CD))
                .isInstanceOf(ForbiddenException.class);
        evidences.bindToReport(report, List.of(claim(upload)), null, CD);
    }

    @Test
    @DisplayName("已登录上传者的凭证只能本人认领")
    void requiresUploader() throws Exception {
        UUID uploader = UUID.randomUUID();
        ReviewEvidenceUpload upload = upload(new CurrentUser(uploader.toString(), Set.of(ActorRole.MEMBER)));

        assertThatThrownBy(() -> evidences.bindToReport(UUID.randomUUID(),
                List.of(claim(upload)), UUID.randomUUID(), CD)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("已消耗令牌不能再次绑定另一份报告")
    void oneTimeBinding() throws Exception {
        ReviewEvidenceUpload upload = upload(CurrentUser.guest());
        evidences.bindToReport(UUID.randomUUID(), List.of(claim(upload)), null, CD);

        assertThatThrownBy(() -> evidences.bindToReport(UUID.randomUUID(), List.of(claim(upload)), null, CD))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("文件处理失败的凭证即使令牌正确也不能认领")
    void rejectsFailedAsset() throws Exception {
        ReviewEvidenceUpload upload = upload(CurrentUser.guest());
        jdbc.sql("UPDATE media_asset SET processing_status = 'FAILED' WHERE id = :id")
                .param("id", upload.assetId()).update();

        assertThatThrownBy(() -> evidences.bindToReport(UUID.randomUUID(), List.of(claim(upload)), null))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("批量绑定后面的令牌失败时，前一项的归属和成功审计随事务回滚")
    void claimsAreAtomic() throws Exception {
        ReviewEvidenceUpload first = upload(CurrentUser.guest());
        ReviewEvidenceUpload second = upload(CurrentUser.guest());
        List<UUID> ids = List.of(first.assetId(), second.assetId()).stream().sorted().toList();
        UUID report = UUID.randomUUID();
        ReviewEvidenceClaim valid = ids.getFirst().equals(first.assetId()) ? claim(first) : claim(second);
        ReviewEvidenceClaim invalid = new ReviewEvidenceClaim(ids.getLast(), "wrong");

        assertThatThrownBy(() -> evidences.bindToReport(report, List.of(valid, invalid), null))
                .isInstanceOf(ForbiddenException.class);
        assertThat(jdbc.sql("SELECT count(*) FROM media_asset WHERE bound_owner_id = :report")
                .param("report", report).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT granted FROM media_access_audit_log WHERE report_id = :report")
                .param("report", report).query(Boolean.class).list()).containsExactly(false);
    }

    @Test
    @DisplayName("普通会员读取凭证元数据返回拒绝并保留审计")
    void denialSurvivesRollback() throws Exception {
        ReviewEvidenceUpload upload = upload(CurrentUser.guest());
        UUID report = UUID.randomUUID();
        evidences.bindToReport(report, List.of(claim(upload)), null, CD);
        UUID member = UUID.randomUUID();

        assertThatThrownBy(() -> evidences.listReportEvidencesForReviewer(report,
                new CurrentUser(member.toString(), Set.of(ActorRole.MEMBER)), CD)).isInstanceOf(ForbiddenException.class);
        assertThat(jdbc.sql("""
                SELECT granted FROM media_access_audit_log
                WHERE report_id = :report AND actor_user_id = :actor AND action = 'READ_METADATA'
                """).param("report", report).param("actor", member).query(Boolean.class).single()).isFalse();
    }

    @Test
    @DisplayName("审核员只能查看所授权城市中指定报告的凭证")
    void reviewerScope() throws Exception {
        CurrentUser reviewer = new CurrentUser(REVIEWER_ID.toString(), Set.of(ActorRole.REVIEWER));
        ReviewEvidenceUpload upload = upload(CurrentUser.guest());
        UUID report = UUID.randomUUID();
        evidences.bindToReport(report, List.of(claim(upload)), null, CD);

        assertThat(evidences.listReportEvidencesForReviewer(report, reviewer, CD))
                .extracting(ReviewEvidenceSummary::assetId).containsExactly(upload.assetId());
        assertThat(evidences.listReportEvidencesForReviewer(UUID.randomUUID(), reviewer, CD)).isEmpty();
        assertThatThrownBy(() -> evidences.listReportEvidencesForReviewer(report, reviewer, new CityCode("cq")))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("就绪的审核预览按报告归属及城市读取，过期后销毁原件和预览")
    void previewLifecycle() throws Exception {
        CurrentUser reviewer = new CurrentUser(REVIEWER_ID.toString(), Set.of(ActorRole.REVIEWER));
        UUID report = UUID.randomUUID();
        ReviewEvidenceUpload image = upload(CurrentUser.guest());
        evidences.bindToReport(report, List.of(claim(image)), null, CD);
        while (lifecycle.processNext()) {
            // 队列还可能包含本测试类其他场景的已提交资产。
        }

        assertThat(previews.read(report, image.assetId(), CD, reviewer)).startsWith((byte) 0x89, (byte) 'P');
        assertThatThrownBy(() -> previews.read(UUID.randomUUID(), image.assetId(), CD, reviewer))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> previews.read(report, image.assetId(), new CityCode("cq"), reviewer))
                .isInstanceOf(ForbiddenException.class);

        String key = objectKey(image);
        jdbc.sql("UPDATE media_asset SET retention_expires_at=now()-interval '1 minute' WHERE id=?")
                .param(image.assetId()).update();
        assertThatThrownBy(() -> previews.read(report, image.assetId(), CD, reviewer))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(lifecycle.purgeNext()).isTrue();
        assertThat(temp.resolve("private").resolve(key)).doesNotExist();
        assertThat(temp.resolve("private").resolve(BinaryObjectStorage.previewKey(key))).doesNotExist();
    }

    @ParameterizedTest
    @CsvSource({"REVIEWER,cd,200,true", "REVIEWER,cq,403,false", "ADMIN,cq,404,false"})
    @DisplayName("显式城市凭证路径按角色和归属分别交付、拒绝或隐藏，并保存对应访问审计")
    void explicitCityPreviewAudit(ActorRole role, String city, int statusCode, boolean granted) throws Exception {
        jdbc.sql("INSERT INTO city(code, name, site_domain) VALUES ('cq','重庆','cq.example.org') ON CONFLICT DO NOTHING")
                .update();
        UUID report = UUID.randomUUID();
        ReviewEvidenceUpload image = upload(CurrentUser.guest());
        evidences.bindToReport(report, List.of(claim(image)), null, CD);
        while (lifecycle.processNext()) {
            // 测试类共用容器；消费到队列为空，以确保本次创建的材料也已就绪。
        }

        ResultActions result = mvc.perform(get("/api/v1/review/cities/{city}/reports/{report}/evidences/{asset}/content",
                        city, report, image.assetId()).with(user(REVIEWER_ID.toString()).roles(role.roleName())))
                .andExpect(status().is(statusCode));

        String trace = result.andReturn().getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        assertThat(jdbc.sql("""
                SELECT granted FROM media_access_audit_log WHERE asset_id=? AND report_id=? AND actor_user_id=?
                  AND city_code=? AND trace_id=? AND action='READ_CONTENT'
                """).params(image.assetId(), report, REVIEWER_ID, city, trace).query(Boolean.class).single()).isEqualTo(granted);
    }

    private ReviewEvidenceUpload upload(CurrentUser actor) throws IOException {
        try (InputStream input = Objects.requireNonNull(getClass().getResourceAsStream("/media/valid.png"))) {
            return uploads.upload(input, "synthetic.png", "image/png", actor, CD);
        }
    }

    private String objectKey(ReviewEvidenceUpload upload) {
        return jdbc.sql("SELECT object_key FROM media_asset WHERE id = :id")
                .param("id", upload.assetId()).query(String.class).single();
    }

    private ReviewEvidenceClaim claim(ReviewEvidenceUpload upload) {
        return new ReviewEvidenceClaim(upload.assetId(), upload.claimToken());
    }
}
