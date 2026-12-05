package com.studentunion;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "test"})
@Sql("/catalog/discovery.sql")
@DisplayName("通过真实会话提交带私有凭证的报告")
class ReportSubmissionWorkflowPersistenceTests {

    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    @TempDir static Path evidenceRoot;
    private static final String PING = "/api/v1/public/ping";

    @DynamicPropertySource
    static void isolateFiles(DynamicPropertyRegistry properties) {
        properties.add("app.media.private-evidence-root", () -> evidenceRoot.toString());
    }

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcClient jdbc;

    @Test
    @DisplayName("整批认领失败后会员可以用原凭证重试，成功记录与归属一并提交")
    void failedBatchCanBeRetriedWithOriginalClaim() throws Exception {
        Cookie session = register();
        Cookie csrf = CsrfTestTokens.issue(mvc, PING);
        List<Map<String, String>> claims = List.of(upload(csrf, session), upload(csrf, session)).stream()
                .sorted(Comparator.comparing(claim -> UUID.fromString(claim.get("assetId")))).toList();
        Map<String, String> mismatched = Map.of("assetId", claims.getLast().get("assetId"),
                "claimToken", claims.getFirst().get("claimToken"));

        submit(csrf, session, List.of(claims.getFirst(), mismatched)).andExpect(status().isForbidden());
        assertThat(jdbc.sql("SELECT count(*) FROM report").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM media_asset WHERE bound_owner_id IS NULL AND claim_token_hash IS NOT NULL")
                .query(Long.class).single()).isEqualTo(2);

        submit(csrf, session, claims)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rewardEligible").value(true))
                .andExpect(jsonPath("$.evidenceCount").value(2))
                .andExpect(jsonPath("$.reviewStatus").value("PENDING_REVIEW"));
        assertThat(jdbc.sql("""
                SELECT count(*) FROM report r JOIN report_evidence e ON e.report_id = r.id
                JOIN media_asset a ON a.id = e.media_asset_id AND a.bound_owner_id = r.id
                WHERE a.claim_token_hash IS NULL AND a.uploader_user_id = r.author_user_id
                """).query(Long.class).single()).isEqualTo(2);
    }

    private Cookie register() throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc, PING);
        String body = json.writeValueAsString(Map.of("username", "workflow", "password", "DemoPass2026!",
                "confirmPassword", "DemoPass2026!"));
        return Objects.requireNonNull(mvc.perform(post("/api/v1/public/auth/register")
                        .cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getCookie("SU_SESSION"));
    }

    private Map<String, String> upload(Cookie csrf, Cookie session) throws Exception {
        MockMultipartFile file;
        try (InputStream input = Objects.requireNonNull(getClass().getResourceAsStream("/media/valid.png"))) {
            file = new MockMultipartFile("file", "evidence.png", "image/png", input);
        }
        String body = mvc.perform(multipart("/api/v1/public/media/review-evidences").file(file)
                        .cookie(session, csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode result = json.readTree(body);
        return Map.of("assetId", result.get("assetId").asString(), "claimToken", result.get("claimToken").asString());
    }

    private ResultActions submit(Cookie csrf, Cookie session, List<Map<String, String>> claims) throws Exception {
        String body = json.writeValueAsString(Map.of("experienceText", "参观当天有专人讲解路线和预约流程。",
                "valueRating", 4, "recommendationRating", 5, "ageBracket", "25-34", "serviceItems", List.of(),
                "anonymous", false, "evidences", claims));
        return mvc.perform(post("/api/v1/public/listings/A1/reports")
                .cookie(session, csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
