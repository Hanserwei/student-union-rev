package com.studentunion.report.persistence;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.report.application.ReportAudit;
import com.studentunion.report.application.ReportReviews;
import com.studentunion.report.application.ReportSubmissions;
import com.studentunion.report.domain.form.ReportContent;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.ReviewerCityFixture;
import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.testsupport.AdminWriteHttp;
import com.studentunion.shared.web.trace.RequestIdFilter;

import static com.studentunion.report.domain.ApprovalSamples.confirmed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Sql(statements = "TRUNCATE city, tag_group CASCADE")
@Sql("/catalog/discovery.sql")
@DisplayName("报告批量运营与分城驳回")
class ReportBatchPersistenceTests extends AdminWriteHttp {
    private static final CityCode CD = new CityCode("cd");
    private static final CityCode CQ = new CityCode("cq");
    private static final UUID REVIEWER = UUID.randomUUID();
    private static final CurrentUser OPERATOR = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    private static final String REASON = "请补充资料";
    @Autowired
    ReportReviews reviews;
    @Autowired
    ReportSubmissions submissions;

    @BeforeEach
    void grantReviewer() {
        ReviewerCityFixture.grant(jdbc, REVIEWER, CD);
    }

    @Test
    @DisplayName("未获请求城市授权时整批返回 403，待审报告和决策流水均未改变")
    void refusesUnauthorizedCity() throws Exception {
        VersionedTarget<UUID> report = pending(CQ);

        reject(CQ, List.of(report)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));

        assertThat(
                jdbc.sql("SELECT review_status FROM report WHERE id=?").param(report.id()).query(String.class).single())
                .isEqualTo("PENDING_REVIEW");
        assertThat(jdbc.sql("SELECT count(*) FROM report_review_event WHERE report_id=?").param(report.id())
                .query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("同城待审报告各自提交驳回事件与审计，异城和旧版本目标保持待审")
    void recordsOnlySuccessfulDecisions() throws Exception {
        VersionedTarget<UUID> first = pending(CD);
        VersionedTarget<UUID> other = pending(CQ);
        VersionedTarget<UUID> stale = pending(CD);
        VersionedTarget<UUID> last = pending(CD);

        String trace = reject(CD,
                List.of(first, other, new VersionedTarget<>(stale.id(), stale.expectedVersion() + 1), last))
                .andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(2))
                .andExpect(jsonPath("$.failedCount").value(2))
                .andExpect(jsonPath("$.items[0].version").value(first.expectedVersion() + 1))
                .andExpect(jsonPath("$.items[1].id").value(other.id().toString()))
                .andExpect(jsonPath("$.items[1].errorCode").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.items[2].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[3].version").value(last.expectedVersion() + 1))
                .andReturn().getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER);

        assertThat(jdbc.sql("""
                SELECT e.report_id FROM report_review_event e
                  JOIN admin_audit_log a ON a.detail_json->>'eventId'=e.id::text AND a.target_id=e.report_id::text
                  JOIN report r ON r.id=e.report_id AND r.rejection_reason=e.reason
                 WHERE a.trace_id=? AND e.reviewer_user_id=? AND a.actor_user_id=e.reviewer_user_id
                   AND e.decision='REJECT' AND a.action=? AND a.reason=e.reason AND e.reason=?
                """)
                .params(trace, REVIEWER, ReportAudit.REPORT_REJECTED.code(), REASON).query(UUID.class).list())
                .containsExactlyInAnyOrder(first.id(), last.id());
        assertThat(jdbc.sql("SELECT id FROM report WHERE id IN (?,?) AND review_status='PENDING_REVIEW'")
                .params(other.id(), stale.id()).query(UUID.class).list())
                .containsExactlyInAnyOrder(other.id(), stale.id());
    }

    @Test
    @DisplayName("管理员省略城市时可跨城置顶，待审报告的状态冲突仅影响该项")
    void pinsAcrossCities() throws Exception {
        VersionedTarget<UUID> cd = approved(CD);
        VersionedTarget<UUID> pending = pending(CD);
        VersionedTarget<UUID> cq = approved(CQ);
        ObjectNode fields = json.createObjectNode().put("pinned", true);
        fields.set("items", json.valueToTree(List.of(cd, pending, cq)));

        String trace = write(post(ADMIN + "reports/batch-pin").header(CityContextResolver.CITY_HEADER, "INVALID"),
                fields)
                .andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(2))
                .andExpect(jsonPath("$.items[0].version").value(cd.expectedVersion() + 1))
                .andExpect(jsonPath("$.items[1].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[2].version").value(cq.expectedVersion() + 1))
                .andReturn().getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER);

        assertThat(jdbc.sql("""
                SELECT r.id FROM report r JOIN admin_audit_log a ON a.target_id=r.id::text
                 WHERE a.trace_id=? AND a.action=? AND a.city_code=r.city_code AND r.pinned
                """)
                .params(trace, ReportAudit.REPORT_PIN_CHANGED.code()).query(UUID.class).list())
                .containsExactlyInAnyOrder(cd.id(), cq.id());
    }

    @Test
    @DisplayName("显式城市不匹配的置顶请求返回 200 和逐项 404 错误码")
    void pinScopeMismatch() throws Exception {
        VersionedTarget<UUID> other = approved(CQ);
        ObjectNode fields = json.createObjectNode().put("pinned", true).put("cityCode", CD.value());
        fields.set("items", json.valueToTree(List.of(other)));

        write(post(ADMIN + "reports/batch-pin"), fields).andExpect(status().isOk())
                .andExpect(jsonPath("$.succeededCount").value(0)).andExpect(jsonPath("$.failedCount").value(1))
                .andExpect(jsonPath("$.items[0].errorCode").value("RESOURCE_NOT_FOUND"));

        assertThat(jdbc.sql("SELECT pinned FROM report WHERE id=?").param(other.id()).query(Boolean.class).single())
                .isFalse();
    }

    private ResultActions reject(CityCode city, List<VersionedTarget<UUID>> targets) throws Exception {
        ObjectNode fields = json.createObjectNode().put("reason", REASON);
        fields.set("items", json.valueToTree(targets));
        return write(post("/api/v1/review/reports/batch-reject").header(CityContextResolver.CITY_HEADER, city.value())
                .with(user(REVIEWER.toString()).roles(ActorRole.REVIEWER.roleName())), fields);
    }

    private VersionedTarget<UUID> pending(CityCode city) {
        var content = new ReportContent("本次场地指引交流顺利，信息完整。", 4, 5, null, "25-34", null, null, List.of(), null);
        UUID id = submissions.submit(city, "A1", CurrentUser.guest(), true, content, List.of()).reportId();
        return current(id);
    }

    private VersionedTarget<UUID> approved(CityCode city) {
        VersionedTarget<UUID> item = pending(city);
        reviews.approve(item.id(), city, OPERATOR, confirmed(null, null), item.expectedVersion());
        return current(item.id());
    }

    private VersionedTarget<UUID> current(UUID id) {
        long version = jdbc.sql("SELECT version FROM report WHERE id=?").param(id).query(Long.class).single();
        return new VersionedTarget<>(id, version);
    }
}
