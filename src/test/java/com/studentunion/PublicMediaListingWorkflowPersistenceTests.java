package com.studentunion;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.media.application.MediaAudit;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.trace.RequestIdFilter;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql("/catalog/discovery.sql")
@DisplayName("管理端先上传公开素材再新建档案")
class PublicMediaListingWorkflowPersistenceTests {
    private static final String ADMIN = "00000000-0000-0000-0000-000000000091";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    @TempDir
    static Path publicRoot;

    @DynamicPropertySource
    static void isolatePublicRoot(DynamicPropertyRegistry properties) {
        properties.add("app.media.public-storage.local-root", () -> publicRoot.toString());
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    JsonMapper json;

    @Test
    @DisplayName("档案表单可直接持久化预上传原件及缩略图，审计以请求标识关联上传")
    void usesPreuploadedUrlsInDraft() throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");
        MockHttpServletResponse upload = upload(csrf);
        JsonNode media = json.readTree(upload.getContentAsByteArray());
        String url = media.required("url").asString();
        String thumbnail = media.required("thumbnailUrl").asString();

        UUID draftId = createDraft(csrf, url, thumbnail);

        assertThat(jdbc.sql("""
                SELECT count(*) FROM listing_media
                WHERE listing_id = ? AND access_level = 'PUBLIC' AND url = ? AND thumbnail_url = ?
                """).params(draftId, url, thumbnail).query(Long.class).single()).isOne();
        assertThat(jdbc.sql("""
                SELECT count(*) FROM admin_audit_log WHERE module = ? AND action = ?
                  AND actor_user_id = ? AND trace_id = ? AND detail_json->>'objectKey' = ?
                """)
                .params(MediaAudit.MODULE, MediaAudit.PUBLIC_MEDIA_UPLOADED.code(), UUID.fromString(ADMIN),
                        upload.getHeader(RequestIdFilter.REQUEST_ID_HEADER), media.required("objectKey").asString())
                .query(Long.class).single()).isOne();
    }

    private MockHttpServletResponse upload(Cookie csrf) throws Exception {
        byte[] image;
        try (InputStream input = Objects.requireNonNull(getClass().getResourceAsStream("/media/valid.png"))) {
            image = input.readAllBytes();
        }
        return mvc.perform(multipart("/api/v1/admin/media/public")
                .file(new MockMultipartFile("file", image)).file(new MockMultipartFile("thumbnail", image))
                .param("mediaType", "IMAGE").with(user(ADMIN).roles(ActorRole.ADMIN.roleName()))
                .cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue()))
                .andExpect(status().isCreated()).andReturn().getResponse();
    }

    private UUID createDraft(Cookie csrf, String url, String thumbnail) throws Exception {
        String body = """
                {"cityCode":"cd","displayCode":"UPLOAD-1","districtId":"10000000-0000-0000-0000-000000000001",
                 "profile":{"stageName":"公开花名","age":26,"landmark":"地标","profileSummary":"简介",
                            "serviceDescription":"资料说明","verifiedBadge":false},
                 "publicMedia":[{"mediaType":"IMAGE","url":"%s","thumbnailUrl":"%s","sortOrder":0}]}
                """.formatted(url, thumbnail);
        MockHttpServletResponse draft = mvc.perform(post("/api/v1/admin/listings").contentType("application/json")
                .content(body).cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                .with(user(ADMIN).roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isCreated()).andReturn().getResponse();
        return UUID.fromString(json.readTree(draft.getContentAsByteArray()).required("id").asString());
    }
}
