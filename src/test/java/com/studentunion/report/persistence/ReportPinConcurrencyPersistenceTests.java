package com.studentunion.report.persistence;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.report.application.ReportAudit;
import com.studentunion.report.application.ReportReviews;
import com.studentunion.report.application.ReportSubmissions;
import com.studentunion.report.application.ReviewReadService;
import com.studentunion.report.domain.form.ReportContent;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static com.studentunion.report.domain.ApprovalSamples.confirmed;
import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Sql("/catalog/discovery.sql")
@DisplayName("报告运营并发写入")
class ReportPinConcurrencyPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    private static final CityCode CITY = new CityCode("cd");
    private static final CurrentUser ADMIN = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));

    @Autowired
    ReportReviews reviews;
    @Autowired
    ReviewReadService reads;
    @Autowired
    ReportSubmissions submissions;
    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcClient jdbc;

    @Test
    @DisplayName("基于同一快照同时置顶只提交一笔变更，另一请求返回 409")
    void concurrentPins() throws Exception {
        var content = new ReportContent("本次场地指引交流顺利，信息完整。", 4, 5, null, "25-34", null, null, List.of(), null);
        UUID id = submissions.submit(CITY, "A1", CurrentUser.guest(), true, content, List.of()).reportId();
        reviews.approve(id, CITY, ADMIN, confirmed(null, null), reads.detail(id, CITY, ADMIN).version());
        long version = reads.detail(id, CITY, ADMIN).version();
        var start = new CountDownLatch(1);
        Cookie firstToken = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");
        Cookie secondToken = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Integer> first = executor.submit(() -> pin(id, version, firstToken, start));
            Future<Integer> second = executor.submit(() -> pin(id, version, secondToken, start));
            start.countDown();

            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
        assertThat(reads.detail(id, CITY, ADMIN).version()).isEqualTo(version + 1);
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=? AND action=?")
                .params(id.toString(), ReportAudit.REPORT_PIN_CHANGED.code()).query(Long.class).single()).isOne();
    }

    private int pin(UUID id, long version, Cookie token, CountDownLatch start) throws Exception {
        start.await();
        return mvc.perform(patch("/api/v1/admin/reports/{id}/pin", id)
                .with(user(ADMIN.principalId()).roles(ActorRole.ADMIN.roleName())).cookie(token)
                .header(CsrfTestTokens.HEADER_NAME, token.getValue()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"pinned\":true,\"expectedVersion\":%d}".formatted(version)))
                .andReturn().getResponse().getStatus();
    }
}
