package com.studentunion.report.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.report.application.ReportAudit;
import com.studentunion.report.application.ReportReviews;
import com.studentunion.report.application.ReportSubmissions;
import com.studentunion.report.application.ReviewReadService;
import com.studentunion.report.application.review.ReviewEventView;
import com.studentunion.report.application.view.SubmissionReceipt;
import com.studentunion.report.domain.form.ReportContent;
import com.studentunion.report.domain.review.ApprovalFinding;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.ReviewerCityFixture;

import static com.studentunion.report.domain.ApprovalSamples.confirmed;
import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static com.studentunion.shared.web.testsupport.CsrfTestTokens.writeJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "test"})
@Sql("/catalog/discovery.sql")
@Transactional
@DisplayName("报告公开与私有读模型的 PostgreSQL 审核闭环")
class ReportPersistenceTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    private static final UUID AUTHOR = UUID.fromString("00000000-0000-0000-0000-000000000011");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000022");
    private static final UUID REVIEWER_ID = UUID.fromString("00000000-0000-0000-0000-000000000099");
    private static final CurrentUser REVIEWER = new CurrentUser(REVIEWER_ID.toString(), Set.of(ActorRole.REVIEWER));
    private static final CityCode CITY = new CityCode("cd");
    private static final String DETAIL = "/api/v1/public/reports/{id}";
    private static final String LIST = "/api/v1/public/listings/A1/reports";

    @Autowired
    ReportSubmissions submissions;
    @Autowired
    ReportReviews reviews;
    @Autowired
    ReviewReadService reviewReads;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    MockMvc mvc;

    @BeforeEach
    void prepareAuthorsAndReviewer() {
        jdbc.sql("""
                INSERT INTO user_account(id,username,display_name,avatar_url,invite_code,status)
                VALUES (?, 'private-author', '公开笔名', 'https://example.org/author.jpg', 'AUTHOR', 'ACTIVE'),
                       (?, 'private-other', '另一位会员', NULL, 'OTHER', 'ACTIVE')
                """).params(AUTHOR, OTHER).update();
        ReviewerCityFixture.grant(jdbc, REVIEWER_ID, CITY);
    }

    @Test
    @DisplayName("投稿回滚时业务行、Modulith 发布及通知任务均不保留")
    void rollsBackPendingNotification() {
        UUID id = submit(AUTHOR, false);
        UUID event = jdbc.sql("""
                SELECT (serialized_event::jsonb ->> 'eventId')::uuid FROM event_publication
                WHERE listener_id = 'telegrambot.report-submitted' AND serialized_event::jsonb ->> 'reportId' = ?
                """).param(id.toString()).query(UUID.class).single();

        TestTransaction.flagForRollback();
        TestTransaction.end();

        assertThat(jdbc.sql("SELECT id FROM report WHERE id = ?").param(id).query(UUID.class).list()).isEmpty();
        assertThat(jdbc.sql("SELECT id FROM event_publication WHERE serialized_event::jsonb ->> 'eventId' = ?")
                .param(event.toString()).query(UUID.class).list()).isEmpty();
        assertThat(jdbc.sql("SELECT id FROM telegram_bot_delivery WHERE event_id = ?")
                .param(event).query(UUID.class).list()).isEmpty();
    }

    @Test
    @DisplayName("提交后列表不计入待审核报告，详情统一隐藏")
    void pendingReportHidden() throws Exception {
        UUID id = submit(AUTHOR, false);

        mvc.perform(get(LIST)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(DETAIL, id)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("置顶旧报告优先；匿名作者彻底省略，实名作者仅有展示资料")
    void pinnedAndAnonymousProjection() throws Exception {
        UUID pinned = submit(AUTHOR, true);
        approve(pinned);
        UUID named = submit(AUTHOR, false);
        approve(named);
        long version = reviewReads.detail(pinned, CITY, REVIEWER).version();

        writeJson(mvc, patch("/api/v1/admin/reports/{id}/pin", pinned)
                .with(user(OTHER.toString()).roles(ActorRole.ADMIN.roleName())),
                "{\"pinned\":true,\"expectedVersion\":%d}".formatted(version))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(version + 1));

        mvc.perform(get(LIST)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].id").value(pinned.toString()))
                .andExpect(jsonPath("$.items[0].author").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.items[1].id").value(named.toString()))
                .andExpect(jsonPath("$.items[1].author.displayName").value("公开笔名"))
                .andExpect(jsonPath("$.items[1].author.avatarUrl").value("https://example.org/author.jpg"))
                .andExpect(jsonPath("$.items[1].author.length()").value(2));

        mvc.perform(get(DETAIL, pinned)).andExpect(status().isOk())
                .andExpect(jsonPath("$.author").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.rejectionReason").doesNotHaveJsonPath())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .doesNotContain(AUTHOR.toString(), "private-author", "author.jpg", "reviewerUserId",
                                "mediaAssetId"));
    }

    @Test
    @DisplayName("审核事务中写入决策流水及投递记录，回滚后一并消失")
    void recordsDecisionAndPublicationAtomically() {
        UUID id = submit(AUTHOR, false);
        approve(id);

        assertThat(jdbc.sql("SELECT decision FROM report_review_event WHERE report_id=?")
                .param(id).query(String.class).single()).isEqualTo("APPROVE");
        assertThat(publicationCount(id)).isOne();
        assertThat(auditActions(id)).containsExactly(ReportAudit.REPORT_APPROVED.code());

        TestTransaction.flagForRollback();
        TestTransaction.end();

        assertThat(publicationCount(id)).isZero();
        assertThat(auditActions(id)).isEmpty();
        assertThat(jdbc.sql("SELECT count(*) FROM report_review_event WHERE report_id=?")
                .param(id).query(Long.class).single()).isZero();
    }

    @Test
    @DisplayName("档案下架后该档案的已通过报告不可再浏览")
    void hidesReportsOfWithdrawnListings() throws Exception {
        UUID id = submit(AUTHOR, false);
        approve(id);
        jdbc.sql("UPDATE listing SET publish_status='UNPUBLISHED' WHERE city_code='cd' AND display_code='A1'").update();

        mvc.perform(get(DETAIL, id)).andExpect(status().isNotFound());
        mvc.perform(get(LIST)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("撤销合规即时清除公开详情和列表计数")
    void revokesPublicRead() throws Exception {
        UUID id = submit(AUTHOR, false);
        approve(id);
        reviews.revokeCompliance(id, CITY, REVIEWER, "展示授权已撤回", reviewReads.detail(id, CITY, REVIEWER).version());

        mvc.perform(get(LIST)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(DETAIL, id)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("个人列表只读本人提交的报告和驳回原因")
    void ownerViewUsesSessionIdentity() throws Exception {
        UUID rejected = submit(AUTHOR, true);
        reviews.reject(rejected, CITY, REVIEWER, "请补充授权材料", reviewReads.detail(rejected, CITY, REVIEWER).version());
        UUID unrelated = submit(OTHER, false);

        mvc.perform(get("/api/v1/me/reports").with(user(AUTHOR.toString()).roles(ActorRole.MEMBER.roleName())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].reportId").value(rejected.toString()))
                .andExpect(jsonPath("$.items[0].reviewStatus").value("REJECTED"))
                .andExpect(jsonPath("$.items[0].rejectionReason").value("请补充授权材料"))
                .andExpect(jsonPath("$.items[0].listing.displayCode").value("A1"))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .doesNotContain(unrelated.toString()));
    }

    @Test
    @DisplayName("调用方传入的城市不能扩大服务端分配的审核范围")
    void cityAssignmentRequired() {
        UUID id = submit(AUTHOR, false);
        CurrentUser unassigned = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.REVIEWER));

        long version = reviewReads.detail(id, CITY, REVIEWER).version();
        assertThatThrownBy(() -> reviews.approve(id, CITY, unassigned, confirmed(null, null), version))
                .isInstanceOf(ForbiddenException.class);
        assertThat(publicationCount(id)).isZero();
    }

    @Test
    @DisplayName("已获城市授权的审核员也不能审核异城同编号的报告")
    void limitsReviewToObjectCity() {
        UUID otherCityReport = submit(new CityCode("cq"), AUTHOR, false);
        long version = jdbc.sql("SELECT version FROM report WHERE id=?")
                .param(otherCityReport).query(Long.class).single();

        assertThatThrownBy(() -> reviews.approve(otherCityReport, CITY, REVIEWER, confirmed(null, null), version))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"16-19", "18-24"})
    @DisplayName("空值、自填和历史年龄段经过保存、审核及公开读取后保持一致")
    void roundTripsOptionalAge(@Nullable String age) throws Exception {
        var content = new ReportContent("城市导览准时出发，行程安排与说明一致。", 4, 5, null, age, null, null, List.of(), null);
        UUID id = submissions.submit(CITY, "A1", CurrentUser.guest(), true, content, List.of()).reportId();
        assertThat(reviewReads.detail(id, CITY, REVIEWER).content().ageBracket()).isEqualTo(age);

        approve(id);

        mvc.perform(get(DETAIL, id))
                .andExpect(status().isOk())
                .andExpect(age == null ? jsonPath("$.ageBracket").doesNotExist() : jsonPath("$.ageBracket").value(age));
    }

    @Test
    @DisplayName("自填身高与体重、独立核验时间及授权署名经过审批后完整返回")
    void publishesAuthorizedDisplayFields() throws Exception {
        var content = new ReportContent("这是一则用于校验资料回显的完整报告。", 4, 5, "165左右", "25-34",
                "体型匀称", "基本相符", List.of("现场预约"), "55公斤");
        SubmissionReceipt receipt = submissions.submit(CITY, "A1", CurrentUser.guest(), true, content, List.of());
        Instant checked = Instant.parse("2025-01-02T03:04:05Z");

        assertThat(reviewReads.detail(receipt.reportId(), CITY, REVIEWER).content()).isEqualTo(content);
        reviews.approve(receipt.reportId(), CITY, REVIEWER,
                confirmed(checked, "核验小组", ApprovalFinding.MEDIA_BONUS_AUTHORIZED),
                reviewReads.detail(receipt.reportId(), CITY, REVIEWER).version());

        mvc.perform(get(DETAIL, receipt.reportId())).andExpect(status().isOk())
                .andExpect(jsonPath("$.weightLabel").value("55公斤"))
                .andExpect(jsonPath("$.heightLabel").value("165左右"))
                .andExpect(jsonPath("$.verification.verifiedAt").value(checked.toString()))
                .andExpect(jsonPath("$.verification.displayLabel").value("核验小组"));
        assertThat(jdbc.sql("SELECT authorized_media_bonus FROM report_review_event WHERE report_id=?")
                .param(receipt.reportId()).query(Boolean.class).single()).isTrue();
    }

    @Test
    @DisplayName("按已通过和档案检索复查对象，撤销后可重建决策历史与当日工作量")
    void reviewHistoryAfterRevocation() throws Exception {
        UUID id = submit(AUTHOR, false);
        approve(id);
        long version = reviewReads.detail(id, CITY, REVIEWER).version();
        UUID listingId = reviewReads.detail(id, CITY, REVIEWER).listingId();

        mvc.perform(get("/api/v1/review/reports")
                .with(user(REVIEWER.principalId()).roles(ActorRole.REVIEWER.roleName()))
                .param("reviewStatus", "APPROVED").param("complianceStatus", "VERIFIED")
                .param("listingId", listingId.toString()).param("hasEvidence", "false").param("pinned", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].reportId").value(id.toString()))
                .andExpect(jsonPath("$.items[0].version").value(version));

        writeJson(mvc, post("/api/v1/review/reports/{id}/revoke", id)
                .with(user(REVIEWER.principalId()).roles(ActorRole.REVIEWER.roleName())),
                "{\"reason\":\"授权撤回\",\"expectedVersion\":%d}".formatted(version))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/review/reports/{id}/events", id)
                .with(user(REVIEWER.principalId()).roles(ActorRole.REVIEWER.roleName())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].decision").value("APPROVE"))
                .andExpect(jsonPath("$[1].decision").value("REVOKE_COMPLIANCE"))
                .andExpect(jsonPath("$[1].reason").value("授权撤回"));
        assertThat(auditActions(id)).containsExactlyInAnyOrder(ReportAudit.REPORT_APPROVED.code(),
                ReportAudit.REPORT_COMPLIANCE_REVOKED.code());
        assertThat(reviewReads.stats(CITY, REVIEWER).approvedTodayCount()).isOne();
        assertThat(reviewReads.stats(CITY, REVIEWER).revokedCount()).isOne();
    }

    @Test
    @DisplayName("已通过的版本变化使旧页面置顶返回 409，冲突不产生运营流水")
    void staleVersionDoesNotPin() throws Exception {
        UUID id = submit(AUTHOR, false);
        long stale = reviewReads.detail(id, CITY, REVIEWER).version();
        approve(id);

        writeJson(mvc, patch("/api/v1/admin/reports/{id}/pin", id)
                .with(user(OTHER.toString()).roles(ActorRole.ADMIN.roleName())),
                "{\"pinned\":true,\"expectedVersion\":%d}".formatted(stale))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        assertThat(auditActions(id)).containsExactly(ReportAudit.REPORT_APPROVED.code());
    }

    @Test
    @DisplayName("在置顶命令里显式传入异城时统一返回 404")
    void wrongPinCity() throws Exception {
        UUID id = submit(AUTHOR, false);
        approve(id);
        long version = reviewReads.detail(id, CITY, REVIEWER).version();

        writeJson(mvc, patch("/api/v1/admin/reports/{id}/pin", id)
                .with(user(OTHER.toString()).roles(ActorRole.ADMIN.roleName())),
                "{\"pinned\":true,\"cityCode\":\"cq\",\"expectedVersion\":%d}".formatted(version))
                .andExpect(status().isNotFound());

        assertThat(auditActions(id)).containsExactly(ReportAudit.REPORT_APPROVED.code());
    }

    @ParameterizedTest
    @ValueSource(strings = {"approve", "reject", "revoke"})
    @DisplayName("提交陈旧审核版本返回 409，决策、投递和审计记录均无新增")
    void staleReviewDecision(String action) throws Exception {
        UUID id = submit(AUTHOR, false);
        if (action.equals("revoke")) {
            approve(id);
        }
        long version = reviewReads.detail(id, CITY, REVIEWER).version();
        List<String> previousActions = auditActions(id);
        long previousPublications = publicationCount(id);
        List<ReviewEventView> previousEvents = reviewReads.events(id, CITY, REVIEWER);
        jdbc.sql("UPDATE report SET version=version+1 WHERE id=?").param(id).update();
        String payload = action.equals("approve") ? """
                {"contentLawful":true,"publicationAuthorized":true,"evidenceVerified":false,
                 "authorizedMediaBonus":false,"publicSignatureAuthorized":false,"expectedVersion":%d}
                """ : """
                {"reason":"审核依据已变化","expectedVersion":%d}
                """;

        writeJson(mvc, post("/api/v1/review/reports/{id}/{action}", id, action)
                .with(user(REVIEWER.principalId()).roles(ActorRole.REVIEWER.roleName())),
                payload.formatted(version))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        assertThat(reviewReads.detail(id, CITY, REVIEWER).version()).isEqualTo(version + 1);
        assertThat(reviewReads.events(id, CITY, REVIEWER)).isEqualTo(previousEvents);
        assertThat(publicationCount(id)).isEqualTo(previousPublications);
        assertThat(auditActions(id)).isEqualTo(previousActions);
    }

    private void approve(UUID id) {
        long version = reviewReads.detail(id, CITY, REVIEWER).version();
        reviews.approve(id, CITY, REVIEWER, confirmed(null, null), version);
    }

    private List<String> auditActions(UUID id) {
        return jdbc.sql("SELECT action FROM admin_audit_log WHERE target_type=? AND target_id=?")
                .params(ReportAudit.REPORT.type(), id.toString()).query(String.class).list();
    }

    private long publicationCount(UUID id) {
        return jdbc.sql("""
                SELECT count(*) FROM event_publication WHERE event_type LIKE '%ReportApprovedEvent'
                    AND serialized_event::jsonb->>'reportId'=?
                """).param(id.toString()).query(Long.class).single();
    }

    private UUID submit(UUID author, boolean anonymous) {
        return submit(CITY, author, anonymous);
    }

    private UUID submit(CityCode city, UUID author, boolean anonymous) {
        var content = new ReportContent("当天体验的预约说明清晰，工作人员提前介绍了场地。", 4, 5,
                null, "25-34", null, null, List.of("场地参观"), null);
        SubmissionReceipt receipt = submissions.submit(city, "A1", new CurrentUser(author.toString(),
                Set.of(ActorRole.MEMBER)), anonymous, content, List.of());
        return receipt.reportId();
    }
}
