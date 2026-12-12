package com.studentunion.catalog.web.admin.listing;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.catalog.application.admin.listing.ListingRealShots;
import com.studentunion.catalog.application.admin.listing.RealShotUpload;
import com.studentunion.catalog.application.admin.listing.view.ListingChangeResult;
import com.studentunion.catalog.application.admin.listing.view.RealShotCreated;
import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.ReviewerCityFixture;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.trace.RequestIdFilter;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("档案运营、审核、公开可见性与会员文件事务")
class ListingOperationsPersistenceTests {
    private static final String ADMIN = "00000000-0000-0000-0000-000000000091";
    private static final String REVIEWER = "00000000-0000-0000-0000-000000000092";
    private static final String DISTRICT = "00000000-0000-0000-0000-000000000093";
    private static final String LISTINGS = "/api/v1/admin/listings";
    private static final String REVIEW = "/api/v1/review/listings";
    private static final String PUBLIC = "/api/v1/public/listings/{code}";
    private static final CurrentUser OPERATOR = new CurrentUser(ADMIN, Set.of(ActorRole.ADMIN));

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    @TempDir
    static Path root;

    @DynamicPropertySource
    static void privateRoot(DynamicPropertyRegistry properties) {
        properties.add("app.catalog.member-media-root", () -> root.toString());
        properties.add("app.catalog.member-video-limit", () -> "100B");
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    TransactionTemplate transactions;
    @Autowired
    ListingRealShots shots;

    @BeforeEach
    void twoEnabledCities() {
        jdbc.sql("""
                INSERT INTO city(code, name, site_domain) VALUES ('cd','成都','cd.example.org'),('cq','重庆','cq.example.org')
                ON CONFLICT DO NOTHING
                """).update();
        jdbc.sql("""
                INSERT INTO district(id, city_code, code, name) VALUES (:id, 'cd', 'jj', '锦江') ON CONFLICT DO NOTHING
                """).param("id", UUID.fromString(DISTRICT)).update();
        ReviewerCityFixture.grant(jdbc, UUID.fromString(REVIEWER), new CityCode("cd"));
    }

    @Test
    @DisplayName("档案从草稿到核验发布、营业状态变更与撤销下架，每个成功版本都有同城审计")
    void reviewAndPublicationLifecycle() throws Exception {
        String code = "B1-REVIEW";
        ListingChangeResult draft = draft(code);
        byte[] image = sampleImage();
        RealShotCreated shot = upload(draft, image);
        String review = REVIEW + "/" + draft.id();
        String administration = LISTINGS + "/" + draft.id();
        mvc.perform(get(PUBLIC, code).header(CITY_HEADER, "cd")).andExpect(status().isNotFound());

        mvc.perform(get(review + "/real-shots/{id}/original", shot.mediaId()).header(CITY_HEADER, "cq")
                .with(user(REVIEWER).roles(ActorRole.REVIEWER.roleName())))
                .andExpect(status().isForbidden());
        mvc.perform(get(review + "/real-shots/{id}/original", shot.mediaId()).header(CITY_HEADER, "cd")
                .with(user(REVIEWER).roles(ActorRole.REVIEWER.roleName())))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().contentType("image/png")).andExpect(content().bytes(image));
        ListingChangeResult verified = change(post(review + "/verify"), ActorRole.REVIEWER, """
                {"expectedVersion":%d,"contentLawful":true,"publicationAuthorized":true,"note":"内容与授权已核对"}
                """.formatted(shot.version()));
        ListingChangeResult published = change(post(administration + "/publish"), ActorRole.ADMIN,
                "{\"expectedVersion\":%d}".formatted(verified.version()));
        mvc.perform(get(PUBLIC, code).header(CITY_HEADER, "cd"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.age").doesNotExist())
                .andExpect(jsonPath("$.realShotCount").value(1));

        ListingChangeResult open = change(patch(administration + "/availability"), ActorRole.ADMIN,
                "{\"availabilityStatus\":\"OPEN\",\"expectedVersion\":%d}".formatted(published.version()));
        mvc.perform(get(PUBLIC, code).header(CITY_HEADER, "cd"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.availabilityStatus").value("OPEN"));

        change(post(review + "/revoke"), ActorRole.REVIEWER,
                "{\"expectedVersion\":%d,\"reason\":\"授权已撤回\"}".formatted(open.version()));
        mvc.perform(get(PUBLIC, code).header(CITY_HEADER, "cd")).andExpect(status().isNotFound());
        assertAudit(draft.id());
    }

    @Test
    @DisplayName("运营明确给出错误城市时不能更改其他城市的档案")
    void explicitCityScopesVersionedOperation() throws Exception {
        ListingChangeResult draft = draft("B1-CITY-GUARD");
        mvc.perform(authorize(post(LISTINGS + "/{id}/publish", draft.id()), ActorRole.ADMIN)
                .contentType("application/json").content("""
                                {"cityCode":"cq","expectedVersion":%d}
                                """.formatted(draft.version())))
                .andExpect(status().isNotFound());
        assertThat(actions(draft.id())).containsExactly(CatalogAudit.LISTING_CREATED.code());
    }

    @Test
    @DisplayName("上传文件成功后若数据库事务回滚，原件、从属记录和操作审计一起清理")
    void uploadRollbackCleansNewFile() throws Exception {
        ListingChangeResult draft = draft("B1-UPLOAD-ROLLBACK");
        byte[] image = sampleImage();

        RealShotCreated rolledBack = Objects.requireNonNull(transactions.execute(transaction -> {
            RealShotCreated pending = shots.attach(draft.id(), draft.version(),
                    new RealShotUpload(MediaType.IMAGE, 0, new ByteArrayInputStream(image), null), null, OPERATOR);
            assertThat(root.resolve(pending.mediaId().toString()).resolve("original.png")).exists();
            transaction.setRollbackOnly();
            return pending;
        }));

        assertThat(root.resolve(rolledBack.mediaId().toString())).doesNotExist();
        assertThat(mediaCount(draft.id())).isZero();
        assertThat(actions(draft.id())).containsExactly(CatalogAudit.LISTING_CREATED.code());
    }

    @Test
    @DisplayName("删除回滚保留已提交原件，重试成功后才清理目录")
    void removalWaitsForCommit() throws Exception {
        ListingChangeResult draft = draft("B1-DELETE-ROLLBACK");
        RealShotCreated shot = upload(draft, sampleImage());
        Path directory = root.resolve(shot.mediaId().toString());

        transactions.executeWithoutResult(transaction -> {
            shots.remove(draft.id(), shot.version(), shot.mediaId(), null, OPERATOR);
            assertThat(directory.resolve("original.png")).exists();
            transaction.setRollbackOnly();
        });

        assertThat(directory.resolve("original.png")).exists();
        assertThat(mediaCount(draft.id())).isOne();
        shots.remove(draft.id(), shot.version(), shot.mediaId(), null, OPERATOR);
        assertThat(directory).doesNotExist();
        assertThat(mediaCount(draft.id())).isZero();
    }

    @ParameterizedTest
    @CsvSource({"REVIEWER,cd,200", "REVIEWER,cq,403", "ADMIN,cq,404"})
    @DisplayName("显式城市实拍访问按授权及对象归属决定，并持久化每个请求的审计")
    void explicitPreviewAuditsAccess(ActorRole role, String city, int statusCode) throws Exception {
        AuditAction action = statusCode == 200
                ? CatalogAudit.LISTING_REAL_SHOT_PREVIEWED
                : CatalogAudit.LISTING_REAL_SHOT_PREVIEW_DENIED;
        ListingChangeResult draft = draft("B35-PREVIEW-" + statusCode);
        RealShotCreated shot = upload(draft, sampleImage());
        String actor = role == ActorRole.ADMIN ? ADMIN : REVIEWER;
        String route = "/api/v1/review/cities/{city}/listings/{listing}/real-shots/{media}/original";

        ResultActions result = mvc
                .perform(get(route, city, draft.id(), shot.mediaId()).with(user(actor).roles(role.roleName())))
                .andExpect(status().is(statusCode));

        String trace = result.andReturn().getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        assertThat(jdbc.sql("""
                SELECT detail_json->>'mediaId' FROM admin_audit_log WHERE trace_id = ? AND action = ?
                  AND actor_user_id = ? AND city_code = ? AND target_type = ? AND target_id = ?
                """)
                .params(trace, action.code(), UUID.fromString(actor), city, CatalogAudit.LISTING.type(),
                        draft.id().toString())
                .query(String.class).single()).isEqualTo(shot.mediaId().toString());
    }

    @Test
    @DisplayName("上传超限视频返回 413，档案资料与版本审计均不提交")
    void oversizedVideoIsRolledBack() throws Exception {
        ListingChangeResult draft = draft("B35-VIDEO-LIMIT");
        byte[] mp4 = Arrays.copyOf(HexFormat.of().parseHex("000000106674797069736f6d00000000"), 101);
        var file = new MockMultipartFile("file", "clip.mp4", "video/mp4", mp4);

        mvc.perform(authorize(multipart(LISTINGS + "/{id}/real-shots", draft.id()).file(file)
                .param("mediaType", "VIDEO").param("sortOrder", "0")
                .param("expectedVersion", Long.toString(draft.version())), ActorRole.ADMIN))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.code").value("CONTENT_TOO_LARGE"));

        assertThat(mediaCount(draft.id())).isZero();
        assertThat(actions(draft.id())).containsExactly(CatalogAudit.LISTING_CREATED.code());
    }

    private void assertAudit(UUID listingId) {
        assertThat(actions(listingId)).containsExactly(CatalogAudit.LISTING_CREATED.code(),
                CatalogAudit.LISTING_REAL_SHOT_ADDED.code(),
                CatalogAudit.LISTING_COMPLIANCE_VERIFIED.code(), CatalogAudit.LISTING_PUBLISHED.code(),
                CatalogAudit.LISTING_AVAILABILITY_CHANGED.code(), CatalogAudit.LISTING_COMPLIANCE_REVOKED.code());
        assertThat(jdbc.sql("""
                SELECT reason FROM admin_audit_log WHERE target_id = :id AND city_code = 'cd' AND module = :module
                  AND actor_user_id = :actor AND action = :action
                """).param("id", listingId.toString()).param("actor", UUID.fromString(REVIEWER))
                .param("module", CatalogAudit.MODULE)
                .param("action", CatalogAudit.LISTING_COMPLIANCE_REVOKED.code()).query(String.class).single())
                .isEqualTo("授权已撤回");
    }

    private List<String> actions(UUID id) {
        // 以聚合版本排序，在数据库时钟精度不足以区分两个请求时也保持业务顺序。
        return jdbc.sql("""
                SELECT action FROM admin_audit_log WHERE target_type = :targetType AND target_id = :id
                  AND detail_json->>'version' IS NOT NULL
                ORDER BY (detail_json->>'version')::bigint
                """).param("id", id.toString())
                .param("targetType", CatalogAudit.LISTING.type()).query(String.class).list();
    }

    private long mediaCount(UUID id) {
        return jdbc.sql("SELECT count(*) FROM listing_media WHERE listing_id = :id")
                .param("id", id).query(Long.class).single();
    }

    private ListingChangeResult draft(String code) throws Exception {
        String body = """
                {"cityCode":"cd","displayCode":"%s","districtId":"%s","profile":{"stageName":"公开花名",
                 "landmark":"地标","profileSummary":"简介","serviceDescription":"资料说明","verifiedBadge":false}}
                """.formatted(code, DISTRICT);
        ResultActions response = mvc.perform(authorize(post(LISTINGS), ActorRole.ADMIN)
                .contentType("application/json").content(body));
        response.andExpect(status().isCreated()).andExpect(jsonPath("$.publishStatus").value("DRAFT"))
                .andExpect(jsonPath("$.complianceStatus").value("PENDING"));
        ListingChangeResult saved = read(response, ListingChangeResult.class);
        String requestId = response.andReturn().getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        assertThat(jdbc.sql("SELECT trace_id FROM admin_audit_log WHERE target_id=? AND action=?")
                .params(saved.id().toString(), CatalogAudit.LISTING_CREATED.code()).query(String.class).single())
                .isEqualTo(requestId);
        return saved;
    }

    private RealShotCreated upload(ListingChangeResult listing, byte[] image) throws Exception {
        var file = new MockMultipartFile("file", "原件", "application/octet-stream", image);
        ResultActions response = mvc.perform(authorize(multipart(LISTINGS + "/{id}/real-shots", listing.id())
                .file(file).param("mediaType", "IMAGE").param("sortOrder", "0")
                .param("expectedVersion", Long.toString(listing.version())), ActorRole.ADMIN))
                .andExpect(status().isCreated());
        return read(response, RealShotCreated.class);
    }

    private ListingChangeResult change(MockHttpServletRequestBuilder request, ActorRole role, String body)
            throws Exception {
        ResultActions result = mvc.perform(authorize(request, role).header(CITY_HEADER, "cd")
                .contentType("application/json").content(body)).andExpect(status().isOk());
        return read(result, ListingChangeResult.class);
    }

    private <B extends AbstractMockHttpServletRequestBuilder<B>> B authorize(B request, ActorRole role)
            throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");
        return request.cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                .with(user(role == ActorRole.ADMIN ? ADMIN : REVIEWER).roles(role.roleName()));
    }

    private byte[] sampleImage() throws Exception {
        try (InputStream input = Objects.requireNonNull(getClass().getResourceAsStream("/media/valid.png"))) {
            return input.readAllBytes();
        }
    }

    private <T> T read(ResultActions result, Class<T> type) throws Exception {
        return json.readValue(result.andReturn().getResponse().getContentAsByteArray(), type);
    }
}
