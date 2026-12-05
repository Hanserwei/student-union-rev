package com.studentunion.report.persistence;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.shared.domain.ActorRole;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Transactional
@Sql({"/catalog/discovery.sql", "/report/workbench.sql"})
@DisplayName("报告审核与运营工作台的 PostgreSQL 快照")
class ReportWorkbenchPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    private static final String REVIEW = "/api/v1/review/reports";
    private static final String ADMIN = "/api/v1/admin/reports";
    private static final String REJECTED = "60000000-0000-0000-0000-000000000001";
    private static final String APPROVED = "60000000-0000-0000-0000-000000000002";

    @Autowired MockMvc mvc;
    @TestBean Clock clock;

    static Clock clock() {
        return Clock.fixed(Instant.parse("2026-03-04T12:00:00Z"), ZoneOffset.UTC);
    }

    @Test
    @DisplayName("历史驳回详情保留已下架档案编号、花名和反馈，匿名会员只显示投稿类型")
    void rejectedDetail() throws Exception {
        mvc.perform(adminGet(REVIEW + "/" + REJECTED))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayCode").value("A1"))
                .andExpect(jsonPath("$.stageName").value("青竹"))
                .andExpect(jsonPath("$.rejectionReason").value("授权资料不完整"))
                .andExpect(jsonPath("$.anonymous").value(true))
                .andExpect(jsonPath("$.guestSubmission").value(false))
                .andExpect(jsonPath("$.authorUserId").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.createdAt").value("2026-03-01T12:00:00Z"));
    }

    @Test
    @DisplayName("已通过游客报告的详情保留凭证核验、奖励、署名和时间")
    void approvedDetail() throws Exception {
        mvc.perform(adminGet(REVIEW + "/" + APPROVED))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guestSubmission").value(true))
                .andExpect(jsonPath("$.hasVerifiedEvidence").value(true))
                .andExpect(jsonPath("$.authorizedMediaBonus").value(true))
                .andExpect(jsonPath("$.verifiedAt").value("2026-03-03T15:00:00Z"))
                .andExpect(jsonPath("$.publicVerifierLabel").value("资料核验组"))
                .andExpect(jsonPath("$.publishedAt").value("2026-03-04T00:00:00Z"));
    }

    @Test
    @DisplayName("已下架档案的历史报告仍进入原城审核队列并区分匿名会员与游客")
    void reviewQueue() throws Exception {
        mvc.perform(adminGet(REVIEW).param("reviewStatus", "ALL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].displayCode").value("A1"))
                .andExpect(jsonPath("$.items[0].stageName").value("青竹"))
                .andExpect(jsonPath("$.items[0].anonymous").value(true))
                .andExpect(jsonPath("$.items[0].guestSubmission").value(false))
                .andExpect(jsonPath("$.items[1].guestSubmission").value(true));
    }

    @Test
    @DisplayName("运营列表省略城市即跨城分页，相同编号从对应 UUID 取得花名")
    void globalList() throws Exception {
        mvc.perform(adminGet(ADMIN).param("size", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].stageName").value("异城同号"))
                .andExpect(jsonPath("$.items[2].stageName").value("青竹"));
    }

    @Test
    @DisplayName("运营列表可组合城市、档案、审核、合规、凭证和置顶条件")
    void filteredList() throws Exception {
        mvc.perform(adminGet(ADMIN).param("cityCode", "cd").param("reviewStatus", "APPROVED")
                        .param("listingId", "20000000-0000-0000-0000-000000000001")
                        .param("complianceStatus", "VERIFIED").param("hasEvidence", "true").param("pinned", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].reportId").value(APPROVED))
                .andExpect(jsonPath("$.items[0].cityCode").value("cd"))
                .andExpect(jsonPath("$.items[0].evidenceCount").value(1))
                .andExpect(jsonPath("$.items[0].version").value(0));
    }

    @ParameterizedTest
    @CsvSource({"*,1,1,2,1,1,1", "cd,0,0,1,1,1,0", "cq,1,1,1,0,0,1", "unknown,0,0,0,0,0,0"})
    @DisplayName("全站和分城统计准确区分通过决定日与撤销后的当前状态")
    void stats(String scope, int pending, int withEvidence, int approved, int today, int rejected, int revoked)
            throws Exception {
        MockHttpServletRequestBuilder request = adminGet(ADMIN + "/stats");
        if (!scope.equals("*")) {
            request.param("cityCode", scope);
        }
        mvc.perform(request).andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingCount").value(pending))
                .andExpect(jsonPath("$.pendingWithEvidenceCount").value(withEvidence))
                .andExpect(jsonPath("$.approvedCount").value(approved))
                .andExpect(jsonPath("$.approvedTodayCount").value(today))
                .andExpect(jsonPath("$.rejectedCount").value(rejected))
                .andExpect(jsonPath("$.revokedCount").value(revoked));
    }

    private static MockHttpServletRequestBuilder adminGet(String path) {
        return get(path).with(user("00000000-0000-0000-0000-000000000099").roles(ActorRole.ADMIN.roleName()));
    }
}
