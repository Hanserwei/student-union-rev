package com.studentunion.report.web.admin;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.studentunion.report.application.ReportReviews;
import com.studentunion.report.application.ReviewReadService;
import com.studentunion.report.application.admin.ReportPinResult;
import com.studentunion.report.application.admin.ReportPinService;
import com.studentunion.report.application.review.ReviewEventView;
import com.studentunion.report.application.review.ReviewQueueFilter;
import com.studentunion.report.application.review.ReviewStats;
import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.domain.review.ReviewDecision;
import com.studentunion.report.domain.review.ReviewStatus;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.testsupport.WebSliceTestConfig.NOW;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ReportPinController.class, includeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
        pattern = "com[.]studentunion[.]report[.]web[.]review[.]ReviewController"))
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@DisplayName("报告审核历史查询与管理员置顶契约")
class ReportReviewAndPinWebTests {
    private static final CityCode CD = new CityCode("cd");
    private static final CurrentUser REVIEWER = actor(ActorRole.REVIEWER);
    private static final CurrentUser ADMIN = actor(ActorRole.ADMIN);
    private static final UUID ID = UUID.randomUUID();
    private static final String REVIEW = "/api/v1/review/reports";
    private static final PageQuery PAGE = PageQuery.of(0);

    @Autowired MockMvc mvc;
    @MockitoBean ReviewReadService reads;
    @MockitoBean ReportReviews reviews;
    @MockitoBean ReportPinService pins;

    @Test
    @DisplayName("不传筛选参数沿用待审队列")
    void pendingOnly() throws Exception {
        var filter = new ReviewQueueFilter(ReviewStatus.PENDING_REVIEW, null, null, null, null);
        given(reads.list(CD, REVIEWER, filter, PAGE)).willReturn(new PageResult<>(List.of(), PAGE, 0));

        mvc.perform(get(REVIEW).with(as(REVIEWER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("全状态队列可同时约束合规、档案、凭证以及置顶")
    void filters() throws Exception {
        var filter = new ReviewQueueFilter(null, ComplianceStatus.VERIFIED, ID, false, true);
        given(reads.list(CD, REVIEWER, filter, PAGE)).willReturn(new PageResult<>(List.of(), PAGE, 0));

        mvc.perform(get(REVIEW).with(as(REVIEWER)).param("reviewStatus", "ALL").param("complianceStatus", "VERIFIED")
                        .param("listingId", ID.toString()).param("hasEvidence", "false").param("pinned", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query.size").value(PAGE.size()));
    }

    @Test
    @DisplayName("授权城市的统计包含当日决策和带凭证待办")
    void stats() throws Exception {
        given(reads.stats(CD, REVIEWER)).willReturn(new ReviewStats(3, 2, 1, 4));

        mvc.perform(get(REVIEW + "/stats").with(as(REVIEWER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingCount").value(3))
                .andExpect(jsonPath("$.pendingWithEvidenceCount").value(2))
                .andExpect(jsonPath("$.approvedTodayCount").value(1))
                .andExpect(jsonPath("$.revokedCount").value(4));
    }

    @Test
    @DisplayName("决策流水单独表示凭证真实性与素材奖励，并返回稳定事件标识")
    void events() throws Exception {
        var event = new ReviewEventView(UUID.randomUUID(), UUID.fromString(REVIEWER.principalId()),
                ReviewDecision.APPROVE, true, false, true, null, NOW);
        given(reads.events(ID, CD, REVIEWER)).willReturn(List.of(event));

        mvc.perform(get(REVIEW + "/{id}/events", ID).with(as(REVIEWER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].eventId").value(event.eventId().toString()))
                .andExpect(jsonPath("$[0].decision").value("APPROVE"))
                .andExpect(jsonPath("$[0].evidenceVerified").value(false))
                .andExpect(jsonPath("$[0].authorizedMediaBonus").value(true));
    }

    @ParameterizedTest
    @CsvSource({"ADMIN,200", "REVIEWER,403", "MEMBER,403", "GUEST,401"})
    @DisplayName("携带 CSRF 的置顶请求仅允许管理员")
    void pinRoles(ActorRole role, int statusCode) throws Exception {
        Cookie cookie = CsrfTestTokens.issue(mvc);
        given(pins.pin(ID, true, 4L, null, ADMIN)).willReturn(new ReportPinResult(true, 5L));
        MockHttpServletRequestBuilder request = pinRequest().cookie(cookie).header(CsrfTestTokens.HEADER_NAME, cookie.getValue());
        if (role != ActorRole.GUEST) {
            request.with(as(role == ActorRole.ADMIN ? ADMIN : actor(role)));
        }

        mvc.perform(request).andExpect(status().is(statusCode));
    }

    @Test
    @DisplayName("管理员缺少 CSRF 时禁止置顶")
    void csrf() throws Exception {
        mvc.perform(pinRequest().with(as(ADMIN))).andExpect(status().isForbidden());
    }

    private static MockHttpServletRequestBuilder pinRequest() {
        return patch("/api/v1/admin/reports/{id}/pin", ID).contentType(MediaType.APPLICATION_JSON)
                .content("{\"pinned\":true,\"expectedVersion\":4}");
    }

    private static CurrentUser actor(ActorRole role) {
        return new CurrentUser(UUID.randomUUID().toString(), Set.of(role));
    }

    private static RequestPostProcessor as(CurrentUser actor) {
        return user(actor.principalId()).roles(actor.roles().iterator().next().roleName());
    }
}
